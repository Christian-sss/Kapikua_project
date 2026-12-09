package com.projects.kapikua_api.identidad.application.service;

import com.projects.kapikua_api.identidad.application.port.in.ConsultarUsuarioUseCase;
import com.projects.kapikua_api.identidad.application.port.out.UsuarioRepositoryPort;
import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.identidad.domain.model.Usuario;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.DatosIdentidad;
import com.projects.kapikua_api.shared.identidad.ResumenUsuario;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Consultas de identidad que usan los demás contextos (Billetera, Evaluación, Crédito, Cumplimiento). */
@Service
@Transactional(readOnly = true)
public class IdentidadService implements ConsultarUsuarioUseCase {
    private final UsuarioRepositoryPort usuarios;

    public IdentidadService(UsuarioRepositoryPort usuarios) {
        this.usuarios = usuarios;
    }

    @Override
    public Optional<DatosIdentidad> porId(UsuarioId usuarioId) {
        return usuarios
                .porId(usuarioId)
                .map(u -> new DatosIdentidad(
                        u.usuarioId(),
                        u.getDni(),
                        u.getNombres(),
                        u.getApellidos(),
                        u.getCorreo(),
                        u.dniEnmascarado(),
                        u.isIdentidadValidada(),
                        u.isActivo()));
    }

    @Override
    public List<ResumenUsuario> resumenes(Collection<Long> ids) {
        return usuarios.porIds(ids).stream().map(IdentidadService::resumen).toList();
    }

    @Override
    public List<ResumenUsuario> clientesRegistrados(OffsetDateTime desde, OffsetDateTime hasta) {
        return usuarios.registradosEntre(Rol.CLIENTE, desde, hasta).stream().map(IdentidadService::resumen).toList();
    }

    private static ResumenUsuario resumen(Usuario u) {
        return new ResumenUsuario(u.getId(), u.dniEnmascarado(), u.getNombres() + " " + u.getApellidos(),
                u.getFechaCreacion(), u.isActivo());
    }

    @Override
    public String nombreEnmascarado(UsuarioId usuarioId) {
        return usuarios.porId(usuarioId).map(usuario -> {
            var primerNombre = usuario.getNombres().trim().split("\\s+")[0];
            var apellidos = usuario.getApellidos();
            var inicial = apellidos.isBlank() ? "" : Character.toUpperCase(apellidos.trim().charAt(0)) + ".";
            return primerNombre + " " + inicial;
        }).orElse("Usuario Kapikua");
    }
}
