package com.projects.kapikua_api.identidad.application.port.in;

import java.util.Optional;

/**
 * Lo que necesita el filtro de la cookie en cada petición: quién es el usuario del token (con el rol que dice la base,
 * no el token) si sigue activo, y un token renovado para extender la sesión.
 */
public interface ValidarSesionUseCase {
    Optional<UsuarioSesion> validar(String token);

    SesionEmitida renovar(UsuarioSesion usuario);
}
