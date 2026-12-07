package com.projects.kapikua_api.evaluacion.application.port.out;

import com.projects.kapikua_api.evaluacion.domain.model.HistorialCrediticio;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

public interface HistorialRepositoryPort {
    Optional<HistorialCrediticio> porUsuario(UsuarioId usuarioId);

    HistorialCrediticio guardar(HistorialCrediticio historial);

    /** Niveles de los usuarios que ya tienen historial, por id de usuario. */
    Map<Long, Integer> nivelesDe(Collection<UsuarioId> usuarios);
}
