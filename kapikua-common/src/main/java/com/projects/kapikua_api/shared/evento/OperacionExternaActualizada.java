package com.projects.kapikua_api.shared.evento;

/**
 * Cambió el estado de un retiro o una recarga sin que haya una transacción nueva (por ejemplo, el banco recibió la
 * orden o la rechazó). Sirve para refrescar la pantalla del titular en tiempo real.
 */
public record OperacionExternaActualizada(Long billeteraId) {}
