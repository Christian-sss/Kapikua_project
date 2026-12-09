package com.projects.kapikua_api.identidad.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.identidad.application.port.out.UsuarioRepositoryPort;
import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.identidad.domain.model.Usuario;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Usuarios con JPA. Las lecturas convierten dentro de una transacción de solo lectura porque los consentimientos se
 * cargan bajo demanda ({@code open-in-view} está apagado).
 */
@Component
@Transactional(readOnly = true)
class UsuarioPersistenceAdapter implements UsuarioRepositoryPort {
    private final UsuarioJpaRepository repositorio;

    UsuarioPersistenceAdapter(UsuarioJpaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Override
    public Optional<Usuario> porId(UsuarioId id) {
        return repositorio.porId(id).map(UsuarioMapper::aModelo);
    }

    @Override
    public Optional<Usuario> porCorreoODni(String correoODni) {
        return repositorio.porCorreoODni(correoODni).map(UsuarioMapper::aModelo);
    }

    @Override
    public boolean existeDni(String dni) {
        return repositorio.existsByDni(dni);
    }

    @Override
    public boolean existeCorreo(String correo) {
        return repositorio.existsByCorreo(correo);
    }

    @Override
    public List<Usuario> porIds(Collection<Long> ids) {
        return repositorio.findAllById(ids).stream().map(UsuarioMapper::aModelo).toList();
    }

    @Override
    public List<Usuario> registradosEntre(Rol rol, OffsetDateTime desde, OffsetDateTime hasta) {
        return repositorio.findByRolAndFechaCreacionGreaterThanEqualAndFechaCreacionLessThanOrderByFechaCreacionDesc(
                rol, desde, hasta).stream().map(UsuarioMapper::aModelo).toList();
    }

    /**
     * Un usuario nuevo se inserta con sus consentimientos. De uno existente solo se escriben los consentimientos
     * otorgados (INSERT) o revocados (UPDATE de esa fila); la fila del usuario no se reescribe.
     */
    @Override
    @Transactional
    public Usuario guardar(Usuario usuario) {
        if (usuario.getId() == null) {
            return UsuarioMapper.aModelo(repositorio.save(UsuarioMapper.aEntidadNueva(usuario)));
        }
        var fila = repositorio.findById(usuario.getId())
                .orElseThrow(() -> new IllegalStateException("El usuario " + usuario.getId() + " no existe"));
        UsuarioMapper.copiarConsentimientos(usuario, fila);
        return UsuarioMapper.aModelo(repositorio.save(fila));
    }
}
