package com.projects.kapikua_api.asistente.application.port.out;

import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface BorradorRepositoryPort {
    void guardar(Borrador borrador);

    /** Solo si es del usuario y todavía no venció. */
    Optional<Borrador> vigente(UUID id, UsuarioId usuarioId, OffsetDateTime ahora);

    int purgarVencidosAntesDe(OffsetDateTime limite);
}
