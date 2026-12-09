package com.projects.kapikua_api.asistente.application.port.in;

import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;
import java.util.UUID;

/** La pantalla de Kapikua (billetera o créditos) lee el borrador para precargar sus campos. */
public interface LeerBorradorUseCase {
    /** Vacío si no existe, es de otro cliente o ya venció. */
    Optional<Borrador> leer(UUID id, UsuarioId usuarioId);
}
