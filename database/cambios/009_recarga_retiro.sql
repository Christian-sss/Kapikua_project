-- Aplicar después del 008.
-- Recarga con código de pago en efectivo, retiro a una cuenta bancaria propia y conciliación diaria
-- (SRS v1.11: RF-BI-05 a RF-BI-07, CU-17 a CU-19, RN-34 a RN-38, RNF-19 a RNF-21; SAD v1.11, sección 2.8).
-- La base pasa de 16 a 20 tablas: recarga, retiro, cuenta_destino y bandeja_salida.
BEGIN;

-- Saldo en tránsito: lo que corresponde a un retiro en curso. Sigue dentro del saldo hasta que el banco confirma,
-- pero ya no está disponible (RN-36: disponible = saldo - apartado - tránsito).
ALTER TABLE billetera.billetera
    ADD COLUMN saldo_transito NUMERIC(12,2) NOT NULL DEFAULT 0,
    DROP CONSTRAINT chk_billetera_saldos,
    ADD CONSTRAINT chk_billetera_saldos CHECK (saldo >= 0 AND saldo_apartado >= 0 AND saldo_transito >= 0
        AND saldo_apartado + saldo_transito <= saldo);

ALTER TABLE billetera.transaccion
    DROP CONSTRAINT chk_transaccion_tipo,
    ADD CONSTRAINT chk_transaccion_tipo CHECK (tipo IN ('RECARGA', 'RETIRO', 'TRANSFERENCIA', 'PAGO_NEGOCIO',
        'DESEMBOLSO', 'PAGO_CUOTA', 'PAGO_ANTICIPADO'));

-- Recarga (CU-17). referencia: la de Kapikua; codigo_pago: el que entrega la red de recaudación;
-- referencia_proveedor: la del depósito, que llega en la notificación firmada. por_devolver marca un depósito
-- que no se pudo acreditar porque superaba el saldo máximo (RN-34).
CREATE TABLE billetera.recarga (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    billetera_id         BIGINT        NOT NULL REFERENCES billetera.billetera (id),
    monto                NUMERIC(12,2) NOT NULL,
    referencia           VARCHAR(40)   NOT NULL UNIQUE,
    codigo_pago          VARCHAR(20)   NOT NULL UNIQUE,
    referencia_proveedor VARCHAR(40) UNIQUE,
    estado               VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',
    vence_en             TIMESTAMPTZ   NOT NULL,
    por_devolver         BOOLEAN       NOT NULL DEFAULT FALSE,
    transaccion_id       BIGINT UNIQUE REFERENCES billetera.transaccion (id),
    fecha                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    fecha_cierre         TIMESTAMPTZ,
    CONSTRAINT chk_recarga_monto CHECK (monto > 0),
    CONSTRAINT chk_recarga_estado CHECK (estado IN ('PENDIENTE', 'CONFIRMADA', 'VENCIDA')),
    CONSTRAINT chk_recarga_confirmada CHECK ((estado = 'CONFIRMADA') = (transaccion_id IS NOT NULL)),
    CONSTRAINT chk_recarga_cierre CHECK ((estado = 'PENDIENTE') = (fecha_cierre IS NULL)),
    CONSTRAINT chk_recarga_devolucion CHECK (NOT por_devolver
        OR (estado = 'VENCIDA' AND referencia_proveedor IS NOT NULL))
);
CREATE INDEX ix_recarga_billetera ON billetera.recarga (billetera_id, fecha DESC);
CREATE INDEX ix_recarga_pendiente ON billetera.recarga (vence_en) WHERE estado = 'PENDIENTE';

-- Cuenta bancaria propia a la que se retira (RN-35): una vigente por billetera.
CREATE TABLE billetera.cuenta_destino (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    billetera_id   BIGINT       NOT NULL UNIQUE REFERENCES billetera.billetera (id),
    cci            CHAR(20)     NOT NULL,
    banco          VARCHAR(60)  NOT NULL,
    titular        VARCHAR(120) NOT NULL,
    fecha_registro TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_cuenta_cci CHECK (cci ~ '^[0-9]{20}$')
);

-- Retiro (CU-18). Guarda una copia del CCI porque la cuenta de destino puede cambiar después.
CREATE TABLE billetera.retiro (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    billetera_id      BIGINT        NOT NULL REFERENCES billetera.billetera (id),
    cuenta_destino_id BIGINT        NOT NULL REFERENCES billetera.cuenta_destino (id),
    cci               CHAR(20)      NOT NULL,
    monto             NUMERIC(12,2) NOT NULL,
    referencia        VARCHAR(40)   NOT NULL UNIQUE,
    referencia_banco  VARCHAR(40) UNIQUE,
    estado            VARCHAR(11)   NOT NULL DEFAULT 'SOLICITADO',
    motivo            VARCHAR(150),
    transaccion_id    BIGINT UNIQUE REFERENCES billetera.transaccion (id),
    fecha             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    fecha_cierre      TIMESTAMPTZ,
    CONSTRAINT chk_retiro_monto CHECK (monto > 0),
    CONSTRAINT chk_retiro_estado CHECK (estado IN ('SOLICITADO', 'EN_PROCESO', 'COMPLETADO', 'REVERTIDO')),
    CONSTRAINT chk_retiro_completado CHECK ((estado = 'COMPLETADO') = (transaccion_id IS NOT NULL)),
    CONSTRAINT chk_retiro_cierre CHECK ((estado IN ('COMPLETADO', 'REVERTIDO')) = (fecha_cierre IS NOT NULL)),
    CONSTRAINT chk_retiro_revertido CHECK (estado <> 'REVERTIDO' OR motivo IS NOT NULL)
);
CREATE INDEX ix_retiro_billetera ON billetera.retiro (billetera_id, fecha DESC);
CREATE INDEX ix_retiro_abierto ON billetera.retiro (fecha) WHERE estado IN ('SOLICITADO', 'EN_PROCESO');

-- Bandeja de salida (ADR-03): la orden se escribe en la misma transacción que el retiro y un despachador la envía.
CREATE TABLE billetera.bandeja_salida (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    retiro_id       BIGINT      NOT NULL UNIQUE REFERENCES billetera.retiro (id),
    estado          VARCHAR(10) NOT NULL DEFAULT 'PENDIENTE',
    intentos        INT         NOT NULL DEFAULT 0,
    proximo_intento TIMESTAMPTZ NOT NULL DEFAULT now(),
    ultimo_error    VARCHAR(255),
    fecha           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_bandeja_estado CHECK (estado IN ('PENDIENTE', 'ENVIADA', 'FALLIDA')),
    CONSTRAINT chk_bandeja_intentos CHECK (intentos >= 0)
);
CREATE INDEX ix_bandeja_pendiente ON billetera.bandeja_salida (proximo_intento) WHERE estado = 'PENDIENTE';

-- Alertas de la recarga y el retiro (RN-38) y de la conciliación (CU-19). Una diferencia de conciliación puede no
-- tener transacción (por ejemplo, si el proveedor no responde), así que la alerta se identifica por su referencia.
ALTER TABLE cumplimiento.alerta ADD COLUMN referencia VARCHAR(40);
UPDATE cumplimiento.alerta SET referencia = 'TX-' || transaccion_id;
ALTER TABLE cumplimiento.alerta
    ALTER COLUMN referencia SET NOT NULL,
    ALTER COLUMN transaccion_id DROP NOT NULL,
    DROP CONSTRAINT chk_alerta_regla,
    ADD CONSTRAINT chk_alerta_regla CHECK (regla IN ('FRACCIONAMIENTO', 'CERCA_DEL_TOPE', 'TRANSFERENCIAS_SEGUIDAS',
        'RECARGA_RETIRO_RAPIDO', 'CONCILIACION')),
    DROP CONSTRAINT uq_alerta_regla_tx,
    ADD CONSTRAINT uq_alerta_referencia_regla UNIQUE (referencia, regla);

INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, fuente) VALUES
    ('RECARGA_HORAS_VIGENCIA', 24, '2026-12-01', 'Recarga Kapikua (RN-34)'),
    ('RETIRO_HORAS_CONFIRMACION', 24, '2026-12-01', 'Retiro Kapikua (RN-37)'),
    ('NOTIFICACION_MINUTOS_FIRMA', 5, '2026-12-01', 'Seguridad Kapikua (RNF-20)'),
    ('ALERTA_RETIRO_PORC', 90, '2026-12-01', 'Reglas de alerta Kapikua (RN-38)'),
    ('ALERTA_RETIRO_HORAS', 24, '2026-12-01', 'Reglas de alerta Kapikua (RN-38)');

COMMIT;
