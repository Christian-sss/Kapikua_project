package com.projects.kapikua_api.shared.evento;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CobroRecibido(UsuarioId usuarioId, Long billeteraId, Long transaccionId, Dinero monto,
                            UUID idEvento, OffsetDateTime fecha) implements EventoIntegracion {

    public CobroRecibido(UsuarioId usuarioId, Long billeteraId, Long transaccionId, Dinero monto) {
        this(usuarioId, billeteraId, transaccionId, monto, UUID.randomUUID(), OffsetDateTime.now());
    }
}
