package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.shared.UsuarioId;

/** El usuario de una sesión válida, tal como está hoy en la base. */
public record UsuarioSesion(UsuarioId usuarioId, Rol rol, String nombres) {}
