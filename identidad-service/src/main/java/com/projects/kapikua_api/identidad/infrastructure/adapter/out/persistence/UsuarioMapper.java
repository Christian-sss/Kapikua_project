package com.projects.kapikua_api.identidad.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.identidad.domain.model.Consentimiento;
import com.projects.kapikua_api.identidad.domain.model.Usuario;

import java.util.function.Function;
import java.util.stream.Collectors;

/** Conversión entre el agregado {@link Usuario} (Java puro) y sus filas JPA. */
final class UsuarioMapper {
    private UsuarioMapper() {
    }

    static Usuario aModelo(UsuarioEntity e) {
        return Usuario.reconstituir(e.id, e.dni, e.correo, e.passwordHash, e.nombres, e.apellidos, e.fechaNacimiento,
                e.rol, e.identidadValidada, e.fechaValidacion, e.activo, e.fechaCreacion,
                e.consentimientos.stream().map(UsuarioMapper::aModelo).toList());
    }

    static Consentimiento aModelo(ConsentimientoEntity e) {
        return Consentimiento.reconstituir(e.id, e.tipo, e.versionTexto, e.otorgadoEn, e.revocadoEn);
    }

    static UsuarioEntity aEntidadNueva(Usuario u) {
        var e = new UsuarioEntity();
        e.dni = u.getDni();
        e.correo = u.getCorreo();
        e.passwordHash = u.getPasswordHash();
        e.nombres = u.getNombres();
        e.apellidos = u.getApellidos();
        e.fechaNacimiento = u.getFechaNacimiento();
        e.rol = u.getRol();
        e.identidadValidada = u.isIdentidadValidada();
        e.fechaValidacion = u.getFechaValidacion();
        e.activo = u.isActivo();
        e.fechaCreacion = u.getFechaCreacion();
        u.consentimientos().forEach(c -> e.consentimientos.add(aEntidadNueva(c)));
        return e;
    }

    static ConsentimientoEntity aEntidadNueva(Consentimiento c) {
        var e = new ConsentimientoEntity();
        e.tipo = c.getTipo();
        e.versionTexto = c.getVersionTexto();
        e.otorgadoEn = c.getOtorgadoEn();
        e.revocadoEn = c.getRevocadoEn();
        return e;
    }

    /**
     * Lleva a las filas ya cargadas solo lo que el dominio puede cambiar de un usuario existente: los consentimientos
     * nuevos (sin id) se agregan y a los revocados se les pone {@code revocado_en}. Las columnas del usuario y los
     * demás consentimientos no se tocan, así Hibernate escribe solo esas filas.
     */
    static void copiarConsentimientos(Usuario u, UsuarioEntity e) {
        var filas = e.consentimientos.stream().collect(Collectors.toMap(f -> f.id, Function.identity()));
        for (var c : u.consentimientos()) {
            if (c.getId() == null) {
                e.consentimientos.add(aEntidadNueva(c));
                continue;
            }
            var fila = filas.get(c.getId());
            if (fila == null) {
                throw new IllegalStateException("El consentimiento " + c.getId() + " no es de este usuario");
            }
            if (fila.revocadoEn == null && c.getRevocadoEn() != null) fila.revocadoEn = c.getRevocadoEn();
        }
    }
}
