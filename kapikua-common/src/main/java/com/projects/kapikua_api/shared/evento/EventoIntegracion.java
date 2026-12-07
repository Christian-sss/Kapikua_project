package com.projects.kapikua_api.shared.evento;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Evento que viaja entre servicios por RabbitMQ. {@code idEvento} identifica el evento para que el consumidor lo
 * procese una sola vez; {@code fecha} es el momento en que ocurrió.
 */
public interface EventoIntegracion {
    UUID idEvento();

    OffsetDateTime fecha();
}
