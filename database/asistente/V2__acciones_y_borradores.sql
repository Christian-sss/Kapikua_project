-- =====================================================================
--  KAPIKUA – asistente-service · base kapikua_asistente · V2 (ADR-22, fase 3)
--
--    mensaje.tarjeta  componente fijo de la respuesta: cifras de los servicios dueños, no del modelo (JSON)
--    borrador         operación preparada por el asistente: solo precarga la pantalla, vence a los 15 minutos y
--                     nunca es una operación confirmada. El enlace a la pantalla lleva solo su id.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/asistente/V2__acciones_y_borradores.sql
-- =====================================================================

BEGIN;

ALTER TABLE asistente.mensaje ADD COLUMN tarjeta JSONB;
ALTER TABLE asistente.mensaje ADD CONSTRAINT chk_mensaje_tarjeta CHECK (tarjeta IS NULL OR rol = 'ASISTENTE');

CREATE TABLE asistente.borrador
(
    id         UUID PRIMARY KEY,
    usuario_id BIGINT        NOT NULL,
    accion     VARCHAR(20)   NOT NULL,
    monto      NUMERIC(12, 2),
    cuotas     INTEGER,
    creado     TIMESTAMPTZ   NOT NULL,
    vence      TIMESTAMPTZ   NOT NULL,
    CONSTRAINT chk_borrador_accion CHECK (accion IN ('PAGAR_CUOTA', 'TRANSFERIR', 'RETIRAR', 'RECARGAR', 'SIMULAR_CREDITO')),
    CONSTRAINT chk_borrador_monto CHECK (monto IS NULL OR monto > 0),
    CONSTRAINT chk_borrador_cuotas CHECK (cuotas IS NULL OR cuotas BETWEEN 1 AND 52),
    CONSTRAINT chk_borrador_vence CHECK (vence > creado)
);
CREATE INDEX idx_borrador_vence ON asistente.borrador (vence);

COMMIT;
