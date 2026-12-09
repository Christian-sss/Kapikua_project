-- =====================================================================
--  KAPIKUA – asistente-service · base kapikua_asistente · script base (V1)
--
--  ADR-22 (asistente inteligente con acciones supervisadas). Esquema "asistente":
--    conversacion  conversaciones del cliente (se borran a pedido o al pasar el plazo de conservación)
--    mensaje       mensajes de cada conversación (rol CLIENTE o ASISTENTE)
--    uso_diario    mensajes contados por cliente y día; es aparte para que borrar una conversación no devuelva el cupo
--  usuario_id es un ID lógico: el usuario vive en identidad (ADR-17), por eso no hay llave foránea hacia él.
--  La API no crea tablas.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/asistente/V1__base.sql
--
--  Se aplica UNA sola vez en una base vacía.
-- =====================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS asistente;

CREATE TABLE asistente.conversacion
(
    id          BIGSERIAL PRIMARY KEY,
    usuario_id  BIGINT      NOT NULL,
    creada      TIMESTAMPTZ NOT NULL,
    actualizada TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_conversacion_usuario ON asistente.conversacion (usuario_id, actualizada DESC);
CREATE INDEX idx_conversacion_actualizada ON asistente.conversacion (actualizada);

CREATE TABLE asistente.mensaje
(
    id              BIGSERIAL PRIMARY KEY,
    conversacion_id BIGINT      NOT NULL REFERENCES asistente.conversacion (id) ON DELETE CASCADE,
    rol             VARCHAR(10) NOT NULL,
    texto           TEXT        NOT NULL,
    creado          TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_mensaje_rol CHECK (rol IN ('CLIENTE', 'ASISTENTE')),
    CONSTRAINT chk_mensaje_texto CHECK (length(btrim(texto)) > 0)
);
CREATE INDEX idx_mensaje_conversacion ON asistente.mensaje (conversacion_id, id);

CREATE TABLE asistente.uso_diario
(
    usuario_id BIGINT  NOT NULL,
    dia        DATE    NOT NULL,
    mensajes   INTEGER NOT NULL,
    PRIMARY KEY (usuario_id, dia),
    CONSTRAINT chk_uso_mensajes CHECK (mensajes >= 0)
);

COMMIT;
