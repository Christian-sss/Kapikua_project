package com.projects.kapikua_api.identidad.application.port.out;

import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.Duration;
import java.util.Optional;

/** Emite y lee el JWT de la sesión, el mismo que validan los demás servicios. */
public interface EmisorTokenPort {
    /** Los nombres viajan en el token para que los demás servicios saluden al usuario sin consultar identidad. */
    String emitir(UsuarioId usuarioId, Rol rol, String nombres);

    /** El usuario de un token bien firmado y vigente. */
    Optional<UsuarioId> leer(String token);

    Duration vigencia();
}
