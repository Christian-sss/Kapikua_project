package com.projects.kapikua_api.shared.evento;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Cambió el estado de un retiro o una recarga sin que haya una transacción nueva (por ejemplo, el banco recibió la
 * orden o la rechazó). Sirve para refrescar la pantalla del titular en tiempo real.
 */
public record OperacionExternaActualizada(Long billeteraId, UUID idEvento, OffsetDateTime fecha)
        implements EventoIntegracion {

    public OperacionExternaActualizada(Long billeteraId) {
        this(billeteraId, UUID.randomUUID(), OffsetDateTime.now());
    }
}
