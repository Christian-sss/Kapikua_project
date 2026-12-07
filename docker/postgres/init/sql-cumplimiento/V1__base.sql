-- =====================================================================
--  KAPIKUA – cumplimiento-service · base kapikua_cumplimiento · script base (V1)
--
--  Esquema "cumplimiento" completo (alerta, reclamo, parametro) en su estado actual,
--  y los parámetros vigentes. Resume lo que antes estaba repartido en:
--    kapikua_db_v6_postgresql.sql (esquema cumplimiento y parámetros iniciales)
--    cambios/002 (parámetros del score) y cambios/003 (tasa moratoria)
--    cambios/008 (nivel 0 y aval opcional: parámetros)
--    cambios/009 (recarga y retiro: alerta con referencia, reglas RN-38/CU-19 y parámetros)
--  La API no crea tablas: spring.jpa.hibernate.ddl-auto=validate.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/cumplimiento/V1__base.sql
--
--  Se aplica UNA sola vez en una base vacía. (La tabla evento_procesado de los
--  consumidores va aparte: database/comun/evento_procesado.sql.)
-- =====================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS cumplimiento;
CREATE EXTENSION IF NOT EXISTS btree_gist SCHEMA public;   -- para que las vigencias de un parámetro no se crucen

-- Operación inusual detectada por una regla (RN-28, N10). La revisa el
-- Administrador (en producción, el oficial de cumplimiento).
-- Guarda la transacción que disparó la regla; en el fraccionamiento, las
-- demás operaciones se describen en "detalle".
CREATE TABLE cumplimiento.alerta
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    billetera_id   BIGINT       NOT NULL,             -- ID lógico
    transaccion_id BIGINT,                            -- la operación que la disparó (no hay en una diferencia de conciliación)
    referencia     VARCHAR(40)  NOT NULL,             -- TX-<id> o la referencia de la conciliación
    regla          VARCHAR(25)  NOT NULL,
    detalle        VARCHAR(500) NOT NULL,
    estado         VARCHAR(10)  NOT NULL DEFAULT 'PENDIENTE',
    comentario     VARCHAR(255),
    revisado_por   BIGINT,                            -- usuario ADMINISTRADOR
    fecha          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    fecha_revision TIMESTAMPTZ,
    CONSTRAINT chk_alerta_regla CHECK (regla IN
        ('FRACCIONAMIENTO',            -- 3 o más operaciones en 24 h que juntas superan el tope por operación
         'CERCA_DEL_TOPE',             -- operación de 90 % o más del tope por operación
         'TRANSFERENCIAS_SEGUIDAS',    -- 5 o más transferencias en 10 minutos
         'RECARGA_RETIRO_RAPIDO',      -- RN-38: casi todo lo recargado se retira enseguida
         'CONCILIACION')),             -- CU-19: diferencia entre Kapikua y la red o el banco
    CONSTRAINT chk_alerta_estado CHECK (estado IN ('PENDIENTE', 'DESCARTADA', 'ESCALADA')),
    CONSTRAINT chk_alerta_revision CHECK (estado = 'PENDIENTE' OR
        (revisado_por IS NOT NULL AND fecha_revision IS NOT NULL AND comentario IS NOT NULL)),
    CONSTRAINT uq_alerta_referencia_regla UNIQUE (referencia, regla)   -- la misma regla no se dispara dos veces
);
CREATE INDEX idx_alerta_pendiente ON cumplimiento.alerta (fecha) WHERE estado = 'PENDIENTE';

-- Reclamo del usuario: respuesta en 15 días hábiles (Res. SBS 4036-2022, N7, RN-29).
-- fecha_limite la calcula el dominio contando días hábiles.
CREATE TABLE cumplimiento.reclamo
(
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo          VARCHAR(20)  NOT NULL UNIQUE,     -- p. ej. R-2026-000123, se entrega al cliente
    usuario_id      BIGINT       NOT NULL,
    motivo          VARCHAR(10)  NOT NULL,
    detalle         VARCHAR(500) NOT NULL,
    estado          VARCHAR(10)  NOT NULL DEFAULT 'REGISTRADO',
    fecha_registro  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    fecha_limite    DATE         NOT NULL,
    prorroga        VARCHAR(255),                     -- justificación si se amplía el plazo
    respuesta       VARCHAR(500),
    respondido_por  BIGINT,
    fecha_respuesta TIMESTAMPTZ,
    CONSTRAINT chk_reclamo_motivo CHECK (motivo IN ('OPERACION', 'CREDITO', 'COBRO', 'OTRO')),
    CONSTRAINT chk_reclamo_estado CHECK (estado IN ('REGISTRADO', 'ATENDIDO')),
    CONSTRAINT chk_reclamo_plazo  CHECK (fecha_limite >= fecha_registro::date),
    CONSTRAINT chk_reclamo_respuesta CHECK (estado <> 'ATENDIDO' OR
        (respuesta IS NOT NULL AND respondido_por IS NOT NULL AND fecha_respuesta IS NOT NULL))
);
CREATE INDEX idx_reclamo_usuario ON cumplimiento.reclamo (usuario_id);

-- Parámetros regulatorios y de la política de crédito (RNF-12).
-- Un valor nuevo = un INSERT con su vigencia (script de cambio), sin recompilar.
-- Los valores por nivel usan el prefijo NIVEL_n_.
CREATE TABLE cumplimiento.parametro
(
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo        VARCHAR(40)   NOT NULL,
    valor         NUMERIC(14,4) NOT NULL,
    vigente_desde DATE          NOT NULL,
    vigente_hasta DATE,                               -- NULL = sin fecha de fin
    fuente        VARCHAR(150)  NOT NULL,             -- norma o decisión que lo fija
    CONSTRAINT chk_parametro_codigo   CHECK (codigo ~ '^[A-Z][A-Z0-9_]*$'),
    CONSTRAINT chk_parametro_valor    CHECK (valor >= 0),
    CONSTRAINT chk_parametro_vigencia CHECK (vigente_hasta IS NULL OR vigente_hasta >= vigente_desde),
    -- dos vigencias del mismo parámetro no pueden cruzarse
    CONSTRAINT exc_parametro_vigencia EXCLUDE USING gist (
        codigo WITH =,
        daterange(vigente_desde, vigente_hasta, '[]') WITH &&)
);

-- Ningún registro de cumplimiento se borra (RNF-10).
CREATE OR REPLACE FUNCTION cumplimiento.impedir_borrado() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Los registros de %.% no se borran (RNF-10)', TG_TABLE_SCHEMA, TG_TABLE_NAME;
END $$;
CREATE TRIGGER trg_alerta_sin_borrado BEFORE DELETE ON cumplimiento.alerta
    FOR EACH ROW EXECUTE FUNCTION cumplimiento.impedir_borrado();
CREATE TRIGGER trg_reclamo_sin_borrado BEFORE DELETE ON cumplimiento.reclamo
    FOR EACH ROW EXECUTE FUNCTION cumplimiento.impedir_borrado();
CREATE TRIGGER trg_parametro_sin_borrado BEFORE DELETE ON cumplimiento.parametro
    FOR EACH ROW EXECUTE FUNCTION cumplimiento.impedir_borrado();


-- =====================================================================
--  PARÁMETROS (regulatorios y política de crédito). Para cambiar un valor: cerrar la
--  vigencia anterior (vigente_hasta) e insertar la nueva fila en un script de cambio.
-- =====================================================================
INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, vigente_hasta, fuente) VALUES
-- Regulatorios ---------------------------------------------------------
('UIT',                       5500.0000, '2026-01-01', '2026-12-31', 'UIT 2026'),
('TASA_MAXIMA_TEA',            114.1300, '2026-05-01', '2026-10-31', 'BCRP, Ley 31143 (mayo-octubre 2026)'),
('TASA_MAXIMA_TEA',            114.6800, '2026-11-01', '2027-04-30', 'BCRP, Ley 31143 (noviembre 2026-abril 2027)'),
('TOPE_OPERACION_UIT',           0.6000, '2026-03-01', NULL,         'Res. SBS 00704-2026 (N3, RN-01)'),
('TOPE_SALDO_UIT',               1.9000, '2026-03-01', NULL,         'Res. SBS 00704-2026 (N3, RN-02)'),
('TOPE_RECARGAS_MES_UIT',        1.9000, '2026-03-01', NULL,         'Res. SBS 00704-2026 (N3, RN-03)'),
('TOPE_PAGOS_MES_UIT',           2.8000, '2026-03-01', NULL,         'Res. SBS 00704-2026 (N3, RN-04)'),
('DEUDA_MAX_MICROEMPRESA',   20000.0000, '2026-01-01', NULL,         'Res. SBS 11356-2008 (N8, RN-11)'),
('RECLAMO_DIAS_HABILES',        15.0000, '2026-01-01', NULL,         'Res. SBS 4036-2022 (N7, RN-29)'),
-- PENDIENTE: TASA_MORATORIA_MAX. Circular 0008-2021-BCRP: la misma que entre
-- personas ajenas al sistema financiero (15 % de su tasa compensatoria máxima).
-- Tomar el valor de la publicación del BCRP e insertarlo con un script de cambio.

-- Política de crédito: elegibilidad y score -----------------------------
('USO_MIN_DIAS',                30.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-08)'),
('USO_MIN_SEMANAS_COBRO',        3.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-08)'),
('USO_MIN_COBROS',              20.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-08)'),
('SCORE_APTO',                 650.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('SCORE_AJUSTE',               500.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('PORC_AJUSTE',                 60.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('PORC_CAPACIDAD_PAGO',         30.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-12, N9)'),
('CUOTA_MINIMA',                20.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-17)'),
('CUOTAS_MIN',                   4.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
-- Escalera de niveles (RN-14) --------------------------------------------
('NIVEL_1_PORC_CAPACIDAD',      25.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-13)'),
('NIVEL_2_PORC_CAPACIDAD',      50.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-13)'),
('NIVEL_3_PORC_CAPACIDAD',      75.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-13)'),
('NIVEL_4_PORC_CAPACIDAD',     100.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-13)'),
('NIVEL_1_MAX_CUOTAS',           8.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
('NIVEL_2_MAX_CUOTAS',          12.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
('NIVEL_3_MAX_CUOTAS',          16.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
('NIVEL_4_MAX_CUOTAS',          24.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
('NIVEL_1_TEA',                 95.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-16: la menor con la tasa máxima)'),
('NIVEL_2_TEA',                 90.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-16: la menor con la tasa máxima)'),
('NIVEL_3_TEA',                 80.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-16: la menor con la tasa máxima)'),
('NIVEL_4_TEA',                 70.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-16: la menor con la tasa máxima)'),
('NIVEL_1_CREDITOS_PARA_SUBIR',  1.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('NIVEL_2_CREDITOS_PARA_SUBIR',  1.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('NIVEL_3_CREDITOS_PARA_SUBIR',  2.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('DIAS_ATRASO_MAX_PARA_SUBIR',   8.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('DIAS_ATRASO_BAJA_NIVEL',       9.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('DIAS_ATRASO_BLOQUEO',         31.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
-- Oferta, retención y aval -----------------------------------------------
('VIGENCIA_OFERTA_DIAS',         7.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-19)'),
('RETENCION_MIN',                5.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-22)'),
('RETENCION_MAX',               15.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-22)'),
('RETENCION_DEFECTO',           10.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-22)'),
('NIVEL_MAX_CON_AVAL',           2.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-21)'),
('MAX_AVALES_SOLICITUD',         3.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-21)'),
('HORAS_RESPUESTA_AVAL',        48.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-21)'),
('DIAS_AVISO_AVAL',              9.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-25)'),
('DIAS_ACTIVACION_AVAL',        15.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-25)'),
-- Alertas (RN-28) y seguridad --------------------------------------------
('ALERTA_FRACC_HORAS',          24.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('ALERTA_FRACC_OPERACIONES',     3.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('ALERTA_PORC_TOPE',            90.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('ALERTA_TRANSF_CANTIDAD',       5.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('ALERTA_TRANSF_MINUTOS',       10.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('SESION_MIN_INACTIVIDAD',      15.0000, '2026-11-01', NULL, 'Seguridad Kapikua (RNF-03)'),
('CODIGO_MIN_VIGENCIA',          5.0000, '2026-11-01', NULL, 'Seguridad Kapikua (RNF-04)');

-- Score (cambio 002) ---------------------------------------------------
INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, vigente_hasta, fuente) VALUES
('PERIODO_COBROS_SEMANAS',      12.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-12): semanas completas para promediar los cobros'),
('SCORE_PESO_REGULARIDAD',     250.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): semanas con cobros / semanas del periodo'),
('SCORE_PESO_HOLGURA',         200.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): 1 - cuota pedida / cuota máxima'),
('SCORE_PESO_HISTORIAL',       200.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): historial de pagos en Kapikua'),
('SCORE_PESO_PAGADORES',       150.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): pagadores distintos en el periodo'),
('SCORE_PESO_ANTIGUEDAD',      100.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): días desde la apertura'),
('SCORE_PESO_CLASIFICACION',   100.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): clasificación SBS'),
('SCORE_REF_PAGADORES',         15.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): pagadores que dan puntaje 100'),
('SCORE_REF_ANTIGUEDAD_DIAS',  180.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): días que dan puntaje 100'),
('SCORE_HISTORIAL_NUEVO',       50.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): puntaje sin créditos previos'),
('SCORE_HISTORIAL_MENOS_POR_DIA', 5.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): puntos menos por día del mayor atraso'),
('SCORE_SBS_NORMAL',           100.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('SCORE_SBS_SIN_HISTORIAL',     70.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('SCORE_SBS_CPP',               40.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)');

-- Tasa moratoria máxima (cambio 003) ------------------------------------
INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, vigente_hasta, fuente) VALUES
('TASA_MORATORIA_MAX', 17.1195, '2026-05-01', '2026-10-31', 'Circular 0008-2021-BCRP: 15 % de 114,13 %'),
('TASA_MORATORIA_MAX', 17.2020, '2026-11-01', '2027-04-30', 'Circular 0008-2021-BCRP: 15 % de 114,68 %');

-- Nivel 0 y aval opcional (cambio 008) ----------------------------------
INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, fuente) VALUES
    ('NIVEL_0_PORC_CAPACIDAD', 100, '2026-11-01', 'Política de crédito: nivel 0 limitado por la capacidad y un tope fijo (RN-13)'),
    ('NIVEL_0_MAX_CUOTAS', 4, '2026-11-01', 'Política de crédito: escalera de niveles (RN-14)'),
    ('NIVEL_0_TEA', 95, '2026-11-01', 'Política de crédito: escalera de niveles (RN-14)'),
    ('NIVEL_0_CREDITOS_PARA_SUBIR', 1, '2026-11-01', 'Política de crédito: cambio de nivel (RN-26)'),
    ('NIVEL_0_TOPE_SIN_AVAL', 150, '2026-11-01', 'Política de crédito: tope fijo del nivel 0 (RN-13, RN-14)'),
    ('NIVEL_0_TOPE_CON_AVAL', 300, '2026-11-01', 'Política de crédito: tope fijo del nivel 0 (RN-13, RN-14)'),
    ('NIVEL_0_USO_MIN_DIAS', 14, '2026-11-01', 'Política de crédito: uso mínimo del nivel 0 (RN-08)'),
    ('NIVEL_0_USO_MIN_SEMANAS_COBRO', 2, '2026-11-01', 'Política de crédito: uso mínimo del nivel 0 (RN-08)'),
    ('NIVEL_0_USO_MIN_COBROS', 8, '2026-11-01', 'Política de crédito: uso mínimo del nivel 0 (RN-08)'),
    ('PORC_SIN_AVAL', 50, '2026-11-01', 'Política de crédito: niveles 1 y 2 sin aval (RN-13)'),
    ('RETENCION_MAX_AVAL', 15, '2026-11-01', 'Política de crédito: retención máxima al aval (RN-25)');

-- Recarga, retiro y alertas RN-38 (cambio 009) --------------------------
INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, fuente) VALUES
    ('RECARGA_HORAS_VIGENCIA', 24, '2026-12-01', 'Recarga Kapikua (RN-34)'),
    ('RETIRO_HORAS_CONFIRMACION', 24, '2026-12-01', 'Retiro Kapikua (RN-37)'),
    ('NOTIFICACION_MINUTOS_FIRMA', 5, '2026-12-01', 'Seguridad Kapikua (RNF-20)'),
    ('ALERTA_RETIRO_PORC', 90, '2026-12-01', 'Reglas de alerta Kapikua (RN-38)'),
    ('ALERTA_RETIRO_HORAS', 24, '2026-12-01', 'Reglas de alerta Kapikua (RN-38)');

COMMIT;
