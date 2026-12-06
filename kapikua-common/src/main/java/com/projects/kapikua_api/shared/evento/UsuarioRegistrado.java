package com.projects.kapikua_api.shared.evento;

import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UsuarioRegistrado(UsuarioId usuarioId, String celular, String nombreNegocio,
                                UUID idEvento, OffsetDateTime fecha) implements EventoIntegracion {

    public UsuarioRegistrado(UsuarioId usuarioId, String celular, String nombreNegocio) {
        this(usuarioId, celular, nombreNegocio, UUID.randomUUID(), OffsetDateTime.now());
    }
}
