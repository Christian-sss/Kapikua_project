-- =====================================================================
--  KAPIKUA – identidad-service · base kapikua_identidad · V2: consentimiento del asistente (ADR-22)
--
--  Antes del primer uso del asistente inteligente, el cliente otorga un consentimiento específico y revocable para
--  que sus datos (minimizados y enmascarados) se envíen al proveedor de IA (Ley 29733). Se registra como un tipo más
--  de identidad.consentimiento.
-- =====================================================================
BEGIN;

ALTER TABLE identidad.consentimiento
    DROP CONSTRAINT chk_consentimiento_tipo,
    ADD CONSTRAINT chk_consentimiento_tipo CHECK (tipo IN
        ('TERMINOS_SERVICIO',          -- contrato de la billetera
         'EVALUACION_CON_BILLETERA',   -- usar su historial transaccional para el score
         'ENVIO_DATOS_EFA',            -- compartir la solicitud con la entidad aliada
         'GARANTIA_AVAL',              -- el aval autoriza el uso de sus datos y la retención
         'ASISTENTE_IA'));             -- enviar sus datos minimizados al proveedor del asistente (ADR-22)

COMMIT;
