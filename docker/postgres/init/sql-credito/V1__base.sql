-- =====================================================================
--  KAPIKUA – credito-service · base kapikua_credito · script base (V1)
--
--  Esquema "credito" completo en su estado actual. Resume lo que antes estaba en:
--    kapikua_db_v6_postgresql.sql (oferta, aval, prestamo, cuota, retencion, pago y triggers de solo inserción)
--    cambios/008 (oferta con o sin aval, deuda del deudor con el aval, retención REEMBOLSO_AVAL)
--  Los estados del desembolso (saga, fase 7) van en V2__estados_desembolso.sql.
--  La API no crea tablas: spring.jpa.hibernate.ddl-auto=validate.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/credito/V1__base.sql
--
--  Se aplica UNA sola vez en una base vacía. (La tabla evento_procesado de los
--  consumidores va aparte: database/comun/evento_procesado.sql.)
-- =====================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS credito;

-- Función compartida: impide UPDATE y DELETE en tablas de solo inserción (RNF-10).
CREATE OR REPLACE FUNCTION public.impedir_modificacion() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'La tabla %.% es de solo inserción (RNF-10): % no permitido',
        TG_TABLE_SCHEMA, TG_TABLE_NAME, TG_OP;
END $$;
-- =====================================================================
--  CREDITO: oferta con la EFA, aval, préstamo, cuotas, retención y pagos
-- =====================================================================

-- La oferta nace PENDIENTE_EFA con la evaluación y vence a los 7 días
-- (los avales se buscan dentro de ese plazo). La EFA la confirma o deniega.
CREATE TABLE credito.oferta
(
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    evaluacion_id        BIGINT        NOT NULL UNIQUE,     -- una evaluación, una oferta (ID lógico)
    usuario_id           BIGINT        NOT NULL,
    codigo_solicitud_efa VARCHAR(30)   UNIQUE,              -- número que devuelve la EFA
    estado               VARCHAR(15)   NOT NULL DEFAULT 'PENDIENTE_EFA',
    -- CondicionesCredito (las fija la EFA; van a la hoja resumen)
    monto                NUMERIC(12,2),
    numero_cuotas        INTEGER ,
    tea                  NUMERIC(6,2),
    tcea                 NUMERIC(6,2),
    monto_cuota          NUMERIC(12,2),
    motivo_denegacion    VARCHAR(255),
    fecha                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    vigente_hasta        DATE          NOT NULL,            -- fecha + 7 días (RN-19)
    con_aval             BOOLEAN,                           -- el cliente elige la oferta con o sin aval; NULL: aún no elige (008)
    version              BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT chk_oferta_estado CHECK (estado IN
        ('PENDIENTE_EFA', 'CONFIRMADA', 'DENEGADA', 'ACEPTADA', 'VENCIDA')),
    CONSTRAINT chk_oferta_vigencia CHECK (vigente_hasta >= fecha::date),
    -- CONFIRMADA y ACEPTADA = la EFA fijó condiciones completas
    CONSTRAINT chk_oferta_condiciones CHECK (estado NOT IN ('CONFIRMADA', 'ACEPTADA') OR (
        codigo_solicitud_efa IS NOT NULL AND monto IS NOT NULL AND numero_cuotas IS NOT NULL
        AND tea IS NOT NULL AND tcea IS NOT NULL AND monto_cuota IS NOT NULL
        AND monto > 0 AND numero_cuotas > 0 AND tea > 0 AND tcea >= tea AND monto_cuota > 0)),
    CONSTRAINT chk_oferta_denegada CHECK (estado <> 'DENEGADA' OR motivo_denegacion IS NOT NULL)
);
CREATE INDEX idx_oferta_usuario ON credito.oferta (usuario_id);

-- Aval (RN-21, RN-25, RN-32): otro usuario respalda el crédito en los niveles 1 y 2.
-- Hasta 3 por oferta (el original y 2 reemplazos): lo controla el dominio.
CREATE TABLE credito.aval
(
    id                              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    oferta_id                       BIGINT       NOT NULL REFERENCES credito.oferta (id),
    usuario_deudor_id               BIGINT       NOT NULL,   -- copia de oferta.usuario_id para el CHECK
    usuario_aval_id                 BIGINT       NOT NULL,
    estado                          VARCHAR(10)  NOT NULL DEFAULT 'PENDIENTE',
    porcentaje_retencion_autorizado NUMERIC(5,2),            -- lo que autoriza retener de sus ventas
    fecha_invitacion                TIMESTAMPTZ  NOT NULL DEFAULT now(),   -- tiene 48 h para responder
    fecha_respuesta                 TIMESTAMPTZ,
    dispositivo_aceptacion          VARCHAR(150),            -- constancia (código de un solo uso, N11)
    fecha_aviso                     TIMESTAMPTZ,             -- aviso por atraso (día 9): evita repetirlo
    fecha_activacion                TIMESTAMPTZ,             -- se retiene de sus ventas (día 15)
    fecha_liberacion                TIMESTAMPTZ,             -- préstamo pagado
    monto_pagado                    NUMERIC(12,2) NOT NULL DEFAULT 0,   -- lo que pagó el aval: deuda del deudor (RN-33, 008)
    monto_reembolsado               NUMERIC(12,2) NOT NULL DEFAULT 0,   -- lo que el deudor ya le devolvió (RN-33, 008)
    version                         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_aval_distinto CHECK (usuario_aval_id <> usuario_deudor_id),
    CONSTRAINT chk_aval_estado CHECK (estado IN ('PENDIENTE', 'ACEPTADO', 'RECHAZADO', 'ACTIVADO', 'LIBERADO')),
    CONSTRAINT chk_aval_porcentaje CHECK (porcentaje_retencion_autorizado IS NULL
        OR porcentaje_retencion_autorizado BETWEEN 5 AND 15),
    CONSTRAINT chk_aval_respuesta CHECK (estado = 'PENDIENTE' OR
        (fecha_respuesta IS NOT NULL AND fecha_respuesta >= fecha_invitacion)),
    -- aceptó: con constancia y porcentaje autorizado
    CONSTRAINT chk_aval_aceptacion CHECK (estado IN ('PENDIENTE', 'RECHAZADO') OR
        (dispositivo_aceptacion IS NOT NULL AND porcentaje_retencion_autorizado IS NOT NULL)),
    CONSTRAINT chk_aval_activado CHECK (estado <> 'ACTIVADO' OR fecha_activacion IS NOT NULL),
    CONSTRAINT chk_aval_liberado CHECK (estado <> 'LIBERADO' OR fecha_liberacion IS NOT NULL),
    CONSTRAINT chk_aval_reembolso CHECK (monto_pagado >= 0 AND monto_reembolsado >= 0
        AND monto_reembolsado <= monto_pagado),
    -- no se invita dos veces a la misma persona para la misma oferta
    CONSTRAINT uq_aval_oferta_persona UNIQUE (oferta_id, usuario_aval_id)
);
-- Un usuario respalda como máximo un préstamo a la vez.
CREATE UNIQUE INDEX uq_aval_una_garantia
    ON credito.aval (usuario_aval_id) WHERE estado IN ('ACEPTADO', 'ACTIVADO');
-- Una oferta tiene a lo sumo un aval en curso (los reemplazos van de uno en uno).
CREATE UNIQUE INDEX uq_aval_en_curso_por_oferta
    ON credito.aval (oferta_id) WHERE estado IN ('PENDIENTE', 'ACEPTADO', 'ACTIVADO');

-- El préstamo aceptado. La deuda oficial es de la EFA; aquí está la copia
-- que Kapikua muestra y cobra, con las condiciones aceptadas y la constancia (N6).
CREATE TABLE credito.prestamo
(
    id                       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    oferta_id                BIGINT        NOT NULL UNIQUE REFERENCES credito.oferta (id),
    usuario_id               BIGINT        NOT NULL,
    codigo_entidad           VARCHAR(20)   NOT NULL,          -- qué EFA otorgó el crédito
    codigo_credito_efa       VARCHAR(30)   NOT NULL UNIQUE,   -- número del crédito en la EFA
    monto                    NUMERIC(12,2) NOT NULL,          -- condiciones aceptadas (copia del contrato)
    tea                      NUMERIC(6,2)  NOT NULL,
    tcea                     NUMERIC(6,2)  NOT NULL,
    porcentaje_retencion     NUMERIC(5,2)  NOT NULL,
    -- ConstanciaAceptacion
    version_hoja_resumen     VARCHAR(20)   NOT NULL,
    fecha_aceptacion         TIMESTAMPTZ   NOT NULL,
    dispositivo_aceptacion   VARCHAR(150)  NOT NULL,
    -- Cargo automático (retención y cobro al vencimiento): autorización expresa y revocable (N6)
    cargo_autorizado         BOOLEAN       NOT NULL DEFAULT FALSE,
    fecha_autorizacion_cargo TIMESTAMPTZ,
    fecha_revocacion_cargo   TIMESTAMPTZ,
    estado                   VARCHAR(10)   NOT NULL DEFAULT 'VIGENTE',
    fecha_desembolso         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version                  BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT chk_prestamo_condiciones CHECK (monto > 0 AND tea > 0 AND tcea >= tea
        AND porcentaje_retencion BETWEEN 5 AND 15),
    CONSTRAINT chk_prestamo_estado CHECK (estado IN ('VIGENTE', 'EN_MORA', 'PAGADO')),
    CONSTRAINT chk_prestamo_cargo CHECK (NOT cargo_autorizado OR fecha_autorizacion_cargo IS NOT NULL),
    CONSTRAINT chk_prestamo_revocacion CHECK (fecha_revocacion_cargo IS NULL OR
        (fecha_autorizacion_cargo IS NOT NULL AND fecha_revocacion_cargo >= fecha_autorizacion_cargo
         AND NOT cargo_autorizado))
);
-- RN-09: un solo préstamo activo por persona.
CREATE UNIQUE INDEX uq_un_prestamo_activo
    ON credito.prestamo (usuario_id) WHERE estado IN ('VIGENTE', 'EN_MORA');

CREATE TABLE credito.cuota
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prestamo_id       BIGINT        NOT NULL REFERENCES credito.prestamo (id),
    numero            INTEGER       NOT NULL,
    fecha_vencimiento DATE          NOT NULL,
    capital           NUMERIC(12,2) NOT NULL,
    interes           NUMERIC(12,2) NOT NULL,
    interes_moratorio NUMERIC(12,2) NOT NULL DEFAULT 0,   -- solo interés: sin penalidades (N4, RN-24)
    monto_pagado      NUMERIC(12,2) NOT NULL DEFAULT 0,   -- suma de credito.pago de esta cuota
    monto_apartado    NUMERIC(12,2) NOT NULL DEFAULT 0,   -- retenido de las ventas para esta cuota
    fecha_pago        DATE,
    estado            VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',
    CONSTRAINT uq_cuota_numero UNIQUE (prestamo_id, numero),
    CONSTRAINT chk_cuota_numero  CHECK (numero > 0),
    CONSTRAINT chk_cuota_montos  CHECK (capital >= 0 AND interes >= 0 AND interes_moratorio >= 0),
    CONSTRAINT chk_cuota_pagado  CHECK (monto_pagado >= 0 AND monto_pagado <= capital + interes + interes_moratorio),
    CONSTRAINT chk_cuota_apartado CHECK (monto_apartado >= 0),
    CONSTRAINT chk_cuota_estado  CHECK (estado IN
        ('PENDIENTE', 'VENCIDA', 'PAGADA',
         'ANULADA')),                                       -- eliminada por un pago anticipado que reduce el plazo
    CONSTRAINT chk_cuota_pagada  CHECK (estado <> 'PAGADA' OR
        (fecha_pago IS NOT NULL AND monto_pagado = capital + interes + interes_moratorio))
);
-- La tarea diaria (CU-13) solo busca cuotas sin pagar.
CREATE INDEX idx_cuota_por_cobrar ON credito.cuota (fecha_vencimiento) WHERE estado IN ('PENDIENTE', 'VENCIDA');

-- Retención (RN-22): cada venta aparta un % para la cuota, como máximo una vez por venta.
-- Solo APARTA dinero dentro de la billetera; el pago a la EFA está en credito.pago.
CREATE TABLE credito.retencion
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cuota_id       BIGINT        NOT NULL REFERENCES credito.cuota (id),
    transaccion_id BIGINT        NOT NULL UNIQUE,       -- la venta (billetera.transaccion): idempotencia
    origen         VARCHAR(14)   NOT NULL,              -- de qué ventas salió (REEMBOLSO_AVAL: 008)
    monto          NUMERIC(12,2) NOT NULL,
    fecha          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_retencion_origen CHECK (origen IN ('DEUDOR', 'AVAL', 'REEMBOLSO_AVAL')),
    CONSTRAINT chk_retencion_monto  CHECK (monto > 0)
);
CREATE INDEX idx_retencion_cuota ON credito.retencion (cuota_id);

-- Pago (RN-23, RN-27, RN-32): todo dinero que sale hacia la EFA para el préstamo.
--   CUOTA      : pago de una cuota (manual, automático al vencimiento o del aval),
--                con la imputación moratorio → interés → capital.
--   ANTICIPADO : pago total o parcial sin penalidad (N6); va a capital.
CREATE TABLE credito.pago
(
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prestamo_id        BIGINT        NOT NULL REFERENCES credito.prestamo (id),
    cuota_id           BIGINT        REFERENCES credito.cuota (id),   -- NULL en un pago anticipado
    transaccion_id     BIGINT        NOT NULL,           -- billetera.transaccion PAGO_CUOTA o PAGO_ANTICIPADO
    tipo               VARCHAR(10)   NOT NULL,
    origen             VARCHAR(7)    NOT NULL DEFAULT 'DEUDOR',
    automatico         BOOLEAN       NOT NULL DEFAULT FALSE,   -- lo hizo la tarea diaria (CU-13)
    modalidad          VARCHAR(13),                      -- solo ANTICIPADO
    monto              NUMERIC(12,2) NOT NULL,
    imputado_moratorio NUMERIC(12,2) NOT NULL DEFAULT 0,
    imputado_interes   NUMERIC(12,2) NOT NULL DEFAULT 0,
    imputado_capital   NUMERIC(12,2) NOT NULL DEFAULT 0,
    fecha              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_pago_tipo    CHECK (tipo IN ('CUOTA', 'ANTICIPADO')),
    CONSTRAINT chk_pago_origen  CHECK (origen IN ('DEUDOR', 'AVAL')),
    CONSTRAINT chk_pago_monto   CHECK (monto > 0),
    CONSTRAINT chk_pago_imputacion CHECK (imputado_moratorio >= 0 AND imputado_interes >= 0
        AND imputado_capital >= 0 AND imputado_moratorio + imputado_interes + imputado_capital = monto),
    CONSTRAINT chk_pago_cuota CHECK (tipo <> 'CUOTA' OR (cuota_id IS NOT NULL AND modalidad IS NULL)),
    CONSTRAINT chk_pago_anticipado CHECK (tipo <> 'ANTICIPADO' OR (
        cuota_id IS NULL AND origen = 'DEUDOR' AND NOT automatico
        AND modalidad IN ('TOTAL', 'REDUCIR_CUOTA', 'REDUCIR_PLAZO')))
);
-- Idempotencia: una transacción paga una cuota una sola vez
-- (una transacción puede cubrir varias cuotas vencidas, una fila por cuota).
CREATE UNIQUE INDEX uq_pago_tx_cuota ON credito.pago (transaccion_id, cuota_id) WHERE cuota_id IS NOT NULL;
CREATE UNIQUE INDEX uq_pago_tx_anticipado ON credito.pago (transaccion_id) WHERE cuota_id IS NULL;
CREATE INDEX idx_pago_prestamo ON credito.pago (prestamo_id);

CREATE TRIGGER trg_retencion_inmutable BEFORE UPDATE OR DELETE ON credito.retencion
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();
CREATE TRIGGER trg_pago_inmutable BEFORE UPDATE OR DELETE ON credito.pago
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();

COMMIT;
