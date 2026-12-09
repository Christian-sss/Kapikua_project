package com.projects.kapikua_api.identidad.application.service;

import com.projects.kapikua_api.identidad.application.port.in.IniciarSesionUseCase;
import com.projects.kapikua_api.identidad.application.port.in.SesionEmitida;
import com.projects.kapikua_api.identidad.application.port.in.UsuarioSesion;
import com.projects.kapikua_api.identidad.application.port.in.ValidarSesionUseCase;
import com.projects.kapikua_api.identidad.application.port.out.CifradorContrasenaPort;
import com.projects.kapikua_api.identidad.application.port.out.EmisorTokenPort;
import com.projects.kapikua_api.identidad.application.port.out.UsuarioRepositoryPort;
import com.projects.kapikua_api.identidad.domain.error.AutenticacionError;
import com.projects.kapikua_api.identidad.domain.model.Usuario;
import com.projects.kapikua_api.shared.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class AutenticacionService implements IniciarSesionUseCase, ValidarSesionUseCase {
    private static final Logger log = LoggerFactory.getLogger(AutenticacionService.class);

    private final UsuarioRepositoryPort usuarios;
    private final CifradorContrasenaPort cifrador;
    private final EmisorTokenPort emisor;
    private final String hashRelleno;

    public AutenticacionService(UsuarioRepositoryPort usuarios, CifradorContrasenaPort cifrador, EmisorTokenPort emisor) {
        this.usuarios = usuarios;
        this.cifrador = cifrador;
        this.emisor = emisor;
        this.hashRelleno = cifrador.cifrar("kapikua-relleno-sin-uso");
    }

    @Override
    public Result<SesionEmitida, AutenticacionError> autenticar(String correoODni, String contrasena) {
        var clave = contrasena == null ? "" : contrasena;
        Optional<Usuario> usuario = (correoODni == null || correoODni.isBlank())
                ? Optional.empty()
                : usuarios.porCorreoODni(correoODni);

        if (usuario.isEmpty()) {
            // Se compara igual contra un hash de relleno para que el tiempo de respuesta no revele si el usuario existe.
            cifrador.coincide(clave, hashRelleno);
            log.info("Inicio de sesión rechazado: credenciales inválidas");
            return Result.err(new AutenticacionError.CredencialesInvalidas());
        }

        var u = usuario.get();
        if (!cifrador.coincide(clave, u.getPasswordHash())) {
            log.info("Inicio de sesión rechazado: credenciales inválidas (usuarioId={})", u.getId());
            return Result.err(new AutenticacionError.CredencialesInvalidas());
        }
        if (!u.isActivo()) {
            log.info("Inicio de sesión rechazado: usuario inactivo (usuarioId={})", u.getId());
            return Result.err(new AutenticacionError.UsuarioInactivo());
        }

        log.info("Inicio de sesión exitoso (usuarioId={}, rol={})", u.getId(), u.getRol());
        return Result.ok(renovar(new UsuarioSesion(u.usuarioId(), u.getRol(), u.getNombres())));
    }

    /** El rol y los nombres salen de la base, no del token: un token viejo no conserva un rol que ya no se tiene. */
    @Override
    public Optional<UsuarioSesion> validar(String token) {
        return emisor.leer(token).flatMap(usuarios::porId).filter(Usuario::isActivo)
                .map(u -> new UsuarioSesion(u.usuarioId(), u.getRol(), u.getNombres()));
    }

    @Override
    public SesionEmitida renovar(UsuarioSesion usuario) {
        return new SesionEmitida(usuario.usuarioId(), usuario.rol(),
                emisor.emitir(usuario.usuarioId(), usuario.rol(), usuario.nombres()), emisor.vigencia());
    }
}
