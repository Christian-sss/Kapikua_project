-- =====================================================================
--  KAPIKUA – evaluacion-service · base kapikua_evaluacion · script base (V1)
--
--  Esquema "evaluacion" completo (historial_crediticio, evaluacion) en su estado actual. Resume lo que antes estaba en:
--    kapikua_db_v6_postgresql.sql (tablas, restricciones, índice y trigger de solo inserción)
--    cambios/008 (nivel 0 de arranque y aval opcional: nivel 0 a 4, monto_sugerido_con_aval, sin requiere_aval)
--  La API no crea tablas: spring.jpa.hibernate.ddl-auto=validate.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/evaluacion/V1__base.sql
--
--  Se aplica UNA sola vez en una base vacía. (La tabla evento_procesado de los
--  consumidores va aparte: database/comun/evento_procesado.sql.)
-- =====================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS evaluacion;

-- Función compartida: impide UPDATE y DELETE en tablas de solo inserción (RNF-10).
CREATE OR REPLACE FUNCTION public.impedir_modificacion() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'La tabla %.% es de solo inserción (RNF-10): % no permitido',
        TG_TABLE_SCHEMA, TG_TABLE_NAME, TG_OP;
END $$;

-- Historial interno en Kapikua: define el nivel de la escalera (RN-14, RN-26). Los clientes nuevos empiezan en el nivel 0.
CREATE TABLE evaluacion.historial_crediticio
(
    usuario_id                BIGINT PRIMARY KEY,                 -- ID lógico del usuario (vive en identidad)
    nivel                     INTEGER  NOT NULL DEFAULT 0,
    creditos_pagados_en_nivel INTEGER  NOT NULL DEFAULT 0,        -- para subir: 1 (niveles 0 a 2) o 2 (nivel 3)
    max_dias_atraso           INTEGER  NOT NULL DEFAULT 0,        -- del crédito en curso: > 8 impide subir
    bloqueado_interno         BOOLEAN  NOT NULL DEFAULT FALSE,    -- atraso > 30 días o el aval tuvo que pagar
    version                   BIGINT   NOT NULL DEFAULT 0,
    CONSTRAINT chk_historial_nivel      CHECK (nivel BETWEEN 0 AND 4),
    CONSTRAINT chk_historial_contadores CHECK (creditos_pagados_en_nivel >= 0 AND max_dias_atraso >= 0)
);

-- Una solicitud evaluada y su recomendación. Inmutable (RN-19, RNF-10).
CREATE TABLE evaluacion.evaluacion
(
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id              BIGINT        NOT NULL,
    -- SolicitudCredito
    monto_solicitado        NUMERIC(12,2) NOT NULL,
    cuotas_solicitadas      INTEGER       NOT NULL,             -- cuotas semanales
    destino                 VARCHAR(20)   NOT NULL,
    -- Datos de la Central de Riesgos (simulada)
    clasificacion_sbs       VARCHAR(12),                        -- NULL = sin historial (N8)
    deuda_total_sistema     NUMERIC(12,2),                      -- (N8, N9)
    score                   INTEGER,                            -- NULL si falló una regla eliminatoria
    recomendacion           VARCHAR(15)   NOT NULL,
    -- CondicionesSugeridas (solo si APTO o APTO_CON_AJUSTE)
    monto_sugerido          NUMERIC(12,2),                      -- monto sin aval
    monto_sugerido_con_aval NUMERIC(12,2),                      -- oferta mejorada con aval (niveles 0 a 2); NULL si no aplica
    cuotas_sugeridas        INTEGER,
    tea_propuesta           NUMERIC(6,2),                       -- ≤ tasa máxima vigente (se valida en el dominio)
    cuota_sugerida          NUMERIC(12,2),
    porcentaje_retencion    NUMERIC(5,2),                       -- 5 a 15 % (RN-22)
    motivo                  VARCHAR(255),                       -- por qué NO_APTO o por qué se ajustó
    factores                JSONB         NOT NULL,             -- FactorEvaluado[]: nombre, valor, puntaje
    fecha                   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_eval_solicitud CHECK (monto_solicitado > 0 AND cuotas_solicitadas > 0),
    CONSTRAINT chk_eval_destino CHECK (destino IN ('CAPITAL_TRABAJO', 'SALUD', 'EDUCACION', 'PAGO_DEUDA', 'OTRO')),
    CONSTRAINT chk_eval_clasificacion CHECK (clasificacion_sbs IS NULL OR
        clasificacion_sbs IN ('NORMAL', 'CPP', 'DEFICIENTE', 'DUDOSO', 'PERDIDA')),
    CONSTRAINT chk_eval_deuda CHECK (deuda_total_sistema IS NULL OR deuda_total_sistema >= 0),
    CONSTRAINT chk_eval_score CHECK (score IS NULL OR score BETWEEN 0 AND 1000),
    CONSTRAINT chk_eval_recomendacion CHECK (recomendacion IN ('APTO', 'APTO_CON_AJUSTE', 'NO_APTO')),
    CONSTRAINT chk_eval_factores CHECK (jsonb_typeof(factores) = 'array'),
    -- APTO y APTO_CON_AJUSTE llevan score y condiciones completas.
    -- Ojo: en SQL "NULL > 0" no es falso, así que se exige IS NOT NULL explícito.
    CONSTRAINT chk_eval_condiciones CHECK (recomendacion = 'NO_APTO' OR (
        score IS NOT NULL
        AND monto_sugerido IS NOT NULL AND cuotas_sugeridas IS NOT NULL
        AND tea_propuesta IS NOT NULL AND cuota_sugerida IS NOT NULL AND porcentaje_retencion IS NOT NULL
        AND monto_sugerido > 0 AND cuotas_sugeridas > 0 AND tea_propuesta > 0 AND cuota_sugerida > 0
        AND porcentaje_retencion BETWEEN 5 AND 15)),
    -- NO_APTO: sin condiciones y con motivo.
    CONSTRAINT chk_eval_no_apto CHECK (recomendacion <> 'NO_APTO' OR (motivo IS NOT NULL
        AND monto_sugerido IS NULL AND monto_sugerido_con_aval IS NULL AND cuotas_sugeridas IS NULL
        AND tea_propuesta IS NULL AND cuota_sugerida IS NULL AND porcentaje_retencion IS NULL)),
    CONSTRAINT chk_eval_con_aval CHECK (monto_sugerido_con_aval IS NULL
        OR (monto_sugerido IS NOT NULL AND monto_sugerido_con_aval > 0)),
    CONSTRAINT chk_eval_ajuste CHECK (recomendacion <> 'APTO_CON_AJUSTE' OR motivo IS NOT NULL)
);
CREATE INDEX idx_evaluacion_usuario ON evaluacion.evaluacion (usuario_id, fecha);

CREATE TRIGGER trg_evaluacion_inmutable BEFORE UPDATE OR DELETE ON evaluacion.evaluacion
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();

COMMIT;
