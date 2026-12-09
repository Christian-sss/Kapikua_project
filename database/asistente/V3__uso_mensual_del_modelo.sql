-- =====================================================================
--  KAPIKUA – asistente-service · base kapikua_asistente · V3 (ADR-22, fase 4)
--
--    uso_modelo  llamadas al proveedor del modelo por mes: control de costos. Al llegar al tope mensual el asistente
--                deja de llamar al proveedor y el cliente continúa en las pantallas de Kapikua.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/asistente/V3__uso_mensual_del_modelo.sql
-- =====================================================================

BEGIN;

CREATE TABLE asistente.uso_modelo
(
    mes      DATE    PRIMARY KEY,
    llamadas INTEGER NOT NULL,
    CONSTRAINT chk_uso_modelo_mes CHECK (EXTRACT(DAY FROM mes) = 1),
    CONSTRAINT chk_uso_modelo_llamadas CHECK (llamadas >= 0)
);

COMMIT;
