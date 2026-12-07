-- =====================================================================
--  KAPIKUA – billetera-service · base kapikua_billetera · V2: retención activa (fase 6)
--
--  CU-06: la retención para la cuota ya no depende de que créditos responda en el momento del cobro.
--    1. Al desembolsar, créditos llama a POST /internal/retenciones/configurar con el porcentaje autorizado.
--    2. Billetera lo guarda en retencion_activa (una por billetera).
--    3. En cada cobro, billetera aparta ese porcentaje en la misma transacción local y publica CobroRecibido con lo
--       apartado. Créditos registra la retención (origen DEUDOR) y devuelve lo que sobre de la cuota.
--    4. Créditos la desactiva (POST /internal/retenciones/desactivar) cuando el préstamo se paga o se revoca el cargo.
--  apartado: registro por referencia de los apartados y liberaciones, que no crean transacción; hace idempotentes
--  POST /internal/apartados y /internal/apartados/liberar (repetir la referencia no vuelve a mover el saldo).
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/billetera/V2__retencion_activa.sql
-- =====================================================================

BEGIN;

CREATE TABLE billetera.retencion_activa
(
    billetera_id BIGINT      PRIMARY KEY REFERENCES billetera.billetera (id),
    porcentaje   INTEGER     NOT NULL,             -- % autorizado de cada cobro (RN-22)
    prestamo_id  BIGINT      NOT NULL,             -- ID lógico del préstamo (vive en créditos)
    fecha        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_retencion_activa_porcentaje CHECK (porcentaje BETWEEN 1 AND 100)
);

CREATE TABLE billetera.apartado
(
    referencia   VARCHAR(60)   PRIMARY KEY,        -- RET-{transaccion} (cobro), o la que envía créditos
    billetera_id BIGINT        NOT NULL REFERENCES billetera.billetera (id),
    tipo         VARCHAR(10)   NOT NULL,
    monto        NUMERIC(12,2) NOT NULL,           -- lo que se apartó o liberó de verdad (puede ser 0)
    fecha        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_apartado_tipo CHECK (tipo IN ('RETENCION', 'APARTAR', 'LIBERAR')),
    CONSTRAINT chk_apartado_monto CHECK (monto >= 0)
);
CREATE INDEX idx_apartado_billetera ON billetera.apartado (billetera_id, fecha);

COMMIT;
