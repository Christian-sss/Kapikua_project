-- Idempotencia de los consumidores de RabbitMQ (fase 2). Se aplica en la base de cada servicio que consume eventos.
CREATE TABLE IF NOT EXISTS evento_procesado (
    id_evento UUID PRIMARY KEY,
    fecha     TIMESTAMPTZ NOT NULL DEFAULT now()
);
