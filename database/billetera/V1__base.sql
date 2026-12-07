-- =====================================================================
--  KAPIKUA – billetera-service · base kapikua_billetera · script base (V1)
--
--  Esquema "billetera" completo en su estado actual. Resume lo que antes estaba en:
--    kapikua_db_v6_postgresql.sql (billetera, transaccion, movimiento, triggers de solo inserción)
--    cambios/007 (estado RETENIDA)
--    cambios/009 (saldo en tránsito, tipo RETIRO, recarga, cuenta_destino, retiro, bandeja_salida)
--  La API no crea tablas: spring.jpa.hibernate.ddl-auto=validate.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/billetera/V1__base.sql
--
--  Se aplica UNA sola vez en una base vacía. (La tabla evento_procesado de los
--  consumidores va aparte: database/comun/evento_procesado.sql.)
-- =====================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS billetera;

-- Función compartida: impide UPDATE y DELETE en tablas de solo inserción (RNF-10).
CREATE OR REPLACE FUNCTION public.impedir_modificacion() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'La tabla %.% es de solo inserción (RNF-10): % no permitido',
        TG_TABLE_SCHEMA, TG_TABLE_NAME, TG_OP;
END $$;

-- Saldo (dinero electrónico). saldo_transito: lo que corresponde a un retiro en curso; sigue dentro del saldo hasta
-- que el banco confirma, pero ya no está disponible (RN-36: disponible = saldo - apartado - tránsito).
CREATE TABLE billetera.billetera
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id     BIGINT        NOT NULL UNIQUE,          -- una billetera por persona (ID lógico, vive en identidad)
    numero_celular VARCHAR(9)    NOT NULL UNIQUE,          -- identificador para transferir
    nombre_negocio VARCHAR(100),                           -- con valor = puede recibir pagos a negocio
    saldo          NUMERIC(12,2) NOT NULL DEFAULT 0,       -- no genera intereses (N1)
    saldo_apartado NUMERIC(12,2) NOT NULL DEFAULT 0,       -- retenido para la cuota: no se puede gastar
    estado         VARCHAR(10)   NOT NULL DEFAULT 'ACTIVA',
    motivo_bloqueo VARCHAR(150),
    fecha_apertura TIMESTAMPTZ   NOT NULL DEFAULT now(),   -- antigüedad para el uso mínimo (RN-08)
    version        BIGINT        NOT NULL DEFAULT 0,       -- bloqueo optimista (@Version, RNF-08)
    saldo_transito NUMERIC(12,2) NOT NULL DEFAULT 0,
    CONSTRAINT chk_billetera_celular CHECK (numero_celular ~ '^9[0-9]{8}$'),
    CONSTRAINT chk_billetera_saldos  CHECK (saldo >= 0 AND saldo_apartado >= 0 AND saldo_transito >= 0
        AND saldo_apartado + saldo_transito <= saldo),
    CONSTRAINT chk_billetera_estado  CHECK (estado IN ('ACTIVA', 'RETENIDA', 'BLOQUEADA')),
    CONSTRAINT chk_billetera_bloqueo CHECK (estado = 'ACTIVA' OR motivo_bloqueo IS NOT NULL)
);

-- Una operación de dinero. Solo se guardan las exitosas (si falla, rollback).
CREATE TABLE billetera.transaccion
(
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tipo        VARCHAR(16)   NOT NULL,
    monto       NUMERIC(12,2) NOT NULL,
    referencia  VARCHAR(60)   NOT NULL UNIQUE,     -- idempotencia (RNF-07)
    descripcion VARCHAR(150),
    fecha       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_transaccion_tipo CHECK (tipo IN ('RECARGA', 'RETIRO', 'TRANSFERENCIA', 'PAGO_NEGOCIO',
        'DESEMBOLSO', 'PAGO_CUOTA', 'PAGO_ANTICIPADO')),
    CONSTRAINT chk_transaccion_monto CHECK (monto > 0)
);
CREATE INDEX idx_transaccion_fecha ON billetera.transaccion (fecha);    -- reportes por día y mes (RF-AD-01)

-- Libro mayor: cada transacción mueve el saldo de 1 o 2 billeteras.
-- "fecha" se copia de la transacción para sumar rápido los acumulados del mes
-- (topes de la SBS) y los cobros semanales (uso mínimo y capacidad de pago).
CREATE TABLE billetera.movimiento
(
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaccion_id  BIGINT        NOT NULL REFERENCES billetera.transaccion (id),
    billetera_id    BIGINT        NOT NULL REFERENCES billetera.billetera (id),
    monto           NUMERIC(12,2) NOT NULL,       -- positivo = entra, negativo = sale
    saldo_posterior NUMERIC(12,2) NOT NULL,
    fecha           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_movimiento_monto CHECK (monto <> 0),
    CONSTRAINT chk_movimiento_saldo CHECK (saldo_posterior >= 0),
    CONSTRAINT uq_movimiento_tx_billetera UNIQUE (transaccion_id, billetera_id)
);
CREATE INDEX idx_movimiento_billetera_fecha ON billetera.movimiento (billetera_id, fecha);

CREATE TRIGGER trg_transaccion_inmutable BEFORE UPDATE OR DELETE ON billetera.transaccion
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();
CREATE TRIGGER trg_movimiento_inmutable BEFORE UPDATE OR DELETE ON billetera.movimiento
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();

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

COMMIT;
