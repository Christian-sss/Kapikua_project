package com.projects.kapikua_api.asistente.domain.model;

import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;

/** Conversación de un cliente. El dueño sale siempre del JWT; nunca de lo que dice el modelo. */
public record Conversacion(Long id, UsuarioId usuarioId, OffsetDateTime creada, OffsetDateTime actualizada) {
    public Conversacion {
        if (id == null || usuarioId == null || creada == null || actualizada == null) {
            throw new IllegalArgumentException("Conversación incompleta");
        }
    }

    public boolean esDe(UsuarioId usuario) {
        return usuarioId.equals(usuario);
    }
}
