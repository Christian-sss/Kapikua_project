package com.projects.kapikua_api.identidad.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Los mismos métodos derivados que tenía {@code UsuarioRepository} antes del refactor. */
interface UsuarioJpaRepository extends JpaRepository<UsuarioEntity, Long> {

    boolean existsByDni(String dni);

    boolean existsByCorreo(String correo);

    Optional<UsuarioEntity> findByCorreoOrDni(String correo, String dni);

    /** Usuarios de un rol creados en [desde, hasta), del más reciente al más antiguo (reporte de clientes). */
    List<UsuarioEntity> findByRolAndFechaCreacionGreaterThanEqualAndFechaCreacionLessThanOrderByFechaCreacionDesc(
            Rol rol, OffsetDateTime desde, OffsetDateTime hasta);

    default Optional<UsuarioEntity> porId(UsuarioId id) {
        return findById(id.valor());
    }

    /** Busca por correo (sin distinguir mayúsculas) o por DNI. */
    default Optional<UsuarioEntity> porCorreoODni(String correoODni) {
        var valor = correoODni == null ? "" : correoODni.trim();
        return findByCorreoOrDni(valor.toLowerCase(), valor);
    }
}
