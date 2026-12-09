package com.projects.kapikua_api.identidad.application.service;

import com.projects.kapikua_api.identidad.application.port.in.RegistrarClienteUseCase;
import com.projects.kapikua_api.identidad.application.port.in.SolicitudRegistro;
import com.projects.kapikua_api.identidad.application.port.out.CelularDisponiblePort;
import com.projects.kapikua_api.identidad.application.port.out.CifradorContrasenaPort;
import com.projects.kapikua_api.identidad.application.port.out.ListasRestrictivasPort;
import com.projects.kapikua_api.identidad.application.port.out.UsuarioRepositoryPort;
import com.projects.kapikua_api.identidad.application.port.out.ValidadorIdentidadPort;
import com.projects.kapikua_api.identidad.domain.error.RegistroError;
import com.projects.kapikua_api.identidad.domain.model.DatosRegistroUsuario;
import com.projects.kapikua_api.identidad.domain.model.Usuario;
import com.projects.kapikua_api.identidad.domain.service.PoliticaContrasena;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.UsuarioRegistrado;
import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

/** Registro de clientes (CU-01). */
@Service
public class RegistroService implements RegistrarClienteUseCase {
    private final UsuarioRepositoryPort usuarios;
    private final ValidadorIdentidadPort validadorIdentidad;
    private final ListasRestrictivasPort listasRestrictivas;
    private final CifradorContrasenaPort cifrador;
    private final CelularDisponiblePort celularDisponible;
    private final PublicadorEventos publicador;
    private final Clock clock;
    private final String versionTerminos;

    public RegistroService(UsuarioRepositoryPort usuarios,
                           ValidadorIdentidadPort validadorIdentidad,
                           ListasRestrictivasPort listasRestrictivas,
                           CifradorContrasenaPort cifrador,
                           CelularDisponiblePort celularDisponible,
                           PublicadorEventos publicador,
                           Clock clock,
                           @Value("${kapikua.terminos.version:v1}") String versionTerminos) {
        this.usuarios = usuarios;
        this.validadorIdentidad = validadorIdentidad;
        this.listasRestrictivas = listasRestrictivas;
        this.cifrador = cifrador;
        this.celularDisponible = celularDisponible;
        this.publicador = publicador;
        this.clock = clock;
        this.versionTerminos = versionTerminos;
    }

    @Override
    @Transactional
    public Result<UsuarioId, RegistroError> registrar(SolicitudRegistro f) {
        if (!f.aceptaTerminos()) {
            return Result.err(new RegistroError.TerminosNoAceptados());
        }
        var politica = PoliticaContrasena.validar(f.contrasena());
        if (politica instanceof Result.Err<Void, RegistroError> err) {
            return Result.err(err.error());
        }

        var datos = new DatosRegistroUsuario(f.dni(), f.correo(), f.celular(), f.fechaNacimiento());
        if (datos.dni() != null && usuarios.existeDni(datos.dni())) {
            return Result.err(new RegistroError.DniDuplicado());
        }
        if (f.correo() != null && usuarios.existeCorreo(datos.correo())) {
            return Result.err(new RegistroError.CorreoDuplicado());
        }
        if (f.celular() == null) {
            return Result.err(new RegistroError.DatoInvalido("celular"));
        }
        if (!celularDisponible.estaLibre(f.celular())) {
            return Result.err(new RegistroError.CelularDuplicado());
        }

        // Sin nombres escritos se usan los que devuelva RENIEC; con nombres, deben coincidir (CU-01, flujo 5a).
        var identidad = f.nombres() == null && f.apellidos() == null
                ? validadorIdentidad.validar(datos.dni(), datos.fechaNacimiento())
                : validadorIdentidad.validar(datos.dni(), datos.fechaNacimiento(), f.nombres(), f.apellidos());
        var enListas = identidad.isPresent() && listasRestrictivas.figuraEnListas(datos.dni());
        var registro = Usuario.registrar(datos, cifrador.cifrar(f.contrasena()), identidad, enListas,
                versionTerminos, OffsetDateTime.now(clock));

        return switch (registro) {
            case Result.Err<Usuario, RegistroError> err -> Result.err(err.error());
            case Result.Ok<Usuario, RegistroError> ok -> {
                var usuarioId = usuarios.guardar(ok.valor()).usuarioId();
                publicador.publicar(new UsuarioRegistrado(usuarioId, f.celular(), nombreNegocio(f)));
                yield Result.ok(usuarioId);
            }
        };
    }

    private static String nombreNegocio(SolicitudRegistro f) {
        var negocio = f.nombreNegocio();
        return negocio == null || negocio.isBlank() ? null : negocio.trim();
    }
}
