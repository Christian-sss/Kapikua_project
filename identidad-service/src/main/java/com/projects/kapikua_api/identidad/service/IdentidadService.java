package com.projects.kapikua_api.identidad.service;

import com.projects.kapikua_api.shared.identidad.DatosIdentidad;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import com.projects.kapikua_api.identidad.entity.Rol;
import com.projects.kapikua_api.identidad.entity.Usuario;
import com.projects.kapikua_api.identidad.repository.UsuarioRepository;
import com.projects.kapikua_api.shared.identidad.ResumenUsuario;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Consultas de identidad que usan los demás contextos (Billetera, Evaluación, Crédito, Cumplimiento). */
@Service
@Transactional(readOnly = true)
public class IdentidadService {

    private final UsuarioRepository usuarios;

    public IdentidadService(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
    }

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

    /** Resumen de reporte de los usuarios pedidos (sin DNI completo). */
    public List<ResumenUsuario> resumenes(Collection<Long> ids) {
        return usuarios.findAllById(ids).stream().map(IdentidadService::resumen).toList();
    }

    /** Clientes registrados en [desde, hasta), del más reciente al más antiguo. */
    public List<ResumenUsuario> clientesRegistrados(OffsetDateTime desde, OffsetDateTime hasta) {
        return usuarios.findByRolAndFechaCreacionGreaterThanEqualAndFechaCreacionLessThanOrderByFechaCreacionDesc(
                Rol.CLIENTE, desde, hasta).stream().map(IdentidadService::resumen).toList();
    }

    private static ResumenUsuario resumen(Usuario u) {
        return new ResumenUsuario(u.getId(), u.dniEnmascarado(), u.getNombres() + " " + u.getApellidos(),
                u.getFechaCreacion(), u.isActivo());
    }

    public String nombreEnmascarado(UsuarioId usuarioId) {
        return usuarios.porId(usuarioId).map(usuario -> {
            var primerNombre = usuario.getNombres().trim().split("\\s+")[0];
            var apellidos = usuario.getApellidos();
            var inicial = apellidos.isBlank() ? "" : Character.toUpperCase(apellidos.trim().charAt(0)) + ".";
            return primerNombre + " " + inicial;
        }).orElse("Usuario Kapikua");
    }

    /** Tipos de consentimiento que el usuario tiene vigentes ({@code Optional.empty()} si el usuario no existe). */
    public Optional<Set<TipoConsentimiento>> consentimientosVigentes(UsuarioId usuarioId) {
        return usuarios.porId(usuarioId).map(u -> {
            var vigentes = EnumSet.noneOf(TipoConsentimiento.class);
            for (var tipo : TipoConsentimiento.values()) if (u.tieneConsentimientoVigente(tipo)) vigentes.add(tipo);
            return vigentes;
        });
    }

    public boolean consentimientoVigente(UsuarioId usuarioId, TipoConsentimiento tipo) {
        return usuarios.porId(usuarioId).map(u -> u.tieneConsentimientoVigente(tipo)).orElse(false);
    }
}
