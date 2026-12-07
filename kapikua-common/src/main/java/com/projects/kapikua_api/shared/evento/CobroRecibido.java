package com.projects.kapikua_api.shared.evento;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un negocio (o una persona) recibió dinero. {@code apartado}: lo que billetera ya apartó para la cuota en la misma
 * transacción del cobro, según la retención activa que configuró créditos (CU-06); cero si no tenía.
 */
public record CobroRecibido(UsuarioId usuarioId, Long billeteraId, Long transaccionId, Dinero monto, Dinero apartado,
                            UUID idEvento, OffsetDateTime fecha) implements EventoIntegracion {

    public CobroRecibido {
        if (apartado == null) apartado = Dinero.CERO;
    }

    public CobroRecibido(UsuarioId usuarioId, Long billeteraId, Long transaccionId, Dinero monto, Dinero apartado) {
        this(usuarioId, billeteraId, transaccionId, monto, apartado, UUID.randomUUID(), OffsetDateTime.now());
    }

    public CobroRecibido(UsuarioId usuarioId, Long billeteraId, Long transaccionId, Dinero monto) {
        this(usuarioId, billeteraId, transaccionId, monto, Dinero.CERO);
    }
}
