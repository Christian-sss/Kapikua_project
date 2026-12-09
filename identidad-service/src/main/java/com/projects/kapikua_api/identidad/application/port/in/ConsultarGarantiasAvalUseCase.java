package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

public interface ConsultarGarantiasAvalUseCase {
    /** RN-39: si el aval tiene vigente su garantía, que incluye la autorización de retención ({@code empty} si no existe). */
    Optional<Boolean> garantiaAvalVigente(UsuarioId usuarioId);
}
