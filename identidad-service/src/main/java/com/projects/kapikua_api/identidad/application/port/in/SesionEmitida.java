package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.Duration;

/** Sesión recién emitida: el JWT para la cookie y cuánto dura. */
public record SesionEmitida(UsuarioId usuarioId, Rol rol, String token, Duration vigencia) {
    @Override
    public String toString() {
        return "SesionEmitida[usuarioId=" + usuarioId + ", rol=" + rol + ", token=****]";
    }
}
