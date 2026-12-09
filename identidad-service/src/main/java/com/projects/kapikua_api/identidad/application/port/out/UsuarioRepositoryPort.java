package com.projects.kapikua_api.identidad.application.port.out;

import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.identidad.domain.model.Usuario;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Los usuarios con sus consentimientos (un solo agregado). */
public interface UsuarioRepositoryPort {
    Optional<Usuario> porId(UsuarioId id);

    /** Busca por correo (sin distinguir mayúsculas) o por DNI. */
    Optional<Usuario> porCorreoODni(String correoODni);

    boolean existeDni(String dni);

    boolean existeCorreo(String correo);

    /** Los que existan de los pedidos, en cualquier orden. */
    List<Usuario> porIds(Collection<Long> ids);

    /** Usuarios de un rol creados en [desde, hasta), del más reciente al más antiguo (reporte de clientes). */
    List<Usuario> registradosEntre(Rol rol, OffsetDateTime desde, OffsetDateTime hasta);

    /**
     * Guarda un usuario nuevo con sus consentimientos, o de uno que ya existe solo los consentimientos otorgados o
     * revocados desde que se leyó. Devuelve el usuario con su identificador.
     */
    Usuario guardar(Usuario usuario);
}
