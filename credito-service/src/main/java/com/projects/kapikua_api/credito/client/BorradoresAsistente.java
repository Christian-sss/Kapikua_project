package com.projects.kapikua_api.credito.client;

import com.projects.kapikua_api.shared.UsuarioId;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Borradores que prepara asistente-service (ADR-22). Vacío si no existe, es de otro cliente o venció. */
public interface BorradoresAsistente {
    record Borrador(String accion, BigDecimal monto, Integer cuotas) {}

    Optional<Borrador> leer(UsuarioId usuarioId, UUID id);
}
