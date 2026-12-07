-- =====================================================================
--  KAPIKUA – credito-service · base kapikua_credito · V2: saga del desembolso (CU-10, fase 7)
--
--  El préstamo se crea PENDIENTE_DESEMBOLSO (con la referencia DES-{codigo_credito_efa}) antes de pedir el abono a
--  billetera-service. Pasa a VIGENTE cuando billetera abona, o a ANULADO si billetera lo rechaza (compensación: se
--  avisa la anulación a la Financiera). Mientras está pendiente no tiene cuotas ni fecha de desembolso.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/credito/V2__estados_desembolso.sql
-- =====================================================================

BEGIN;

ALTER TABLE credito.prestamo
    DROP CONSTRAINT chk_prestamo_estado,
    ALTER COLUMN estado TYPE VARCHAR(20),
    ALTER COLUMN fecha_desembolso DROP NOT NULL,
    ALTER COLUMN fecha_desembolso DROP DEFAULT,
    ADD CONSTRAINT chk_prestamo_estado CHECK (estado IN
        ('PENDIENTE_DESEMBOLSO', 'VIGENTE', 'EN_MORA', 'PAGADO', 'ANULADO')),
    -- Solo el préstamo ya abonado tiene fecha de desembolso.
    ADD CONSTRAINT chk_prestamo_desembolso CHECK (
        (estado IN ('PENDIENTE_DESEMBOLSO', 'ANULADO')) = (fecha_desembolso IS NULL));

-- RN-09: un solo préstamo activo por persona, contando el que espera su abono.
DROP INDEX credito.uq_un_prestamo_activo;
CREATE UNIQUE INDEX uq_un_prestamo_activo
    ON credito.prestamo (usuario_id) WHERE estado IN ('PENDIENTE_DESEMBOLSO', 'VIGENTE', 'EN_MORA');

-- La tarea de reintento (cada minuto) solo busca los pendientes.
CREATE INDEX idx_prestamo_pendiente_desembolso ON credito.prestamo (id) WHERE estado = 'PENDIENTE_DESEMBOLSO';

COMMIT;
