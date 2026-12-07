package com.projects.kapikua_api.shared.seguridad;

import com.projects.kapikua_api.shared.UsuarioAutenticado;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;

/** Usuario que sale de un JWT válido: el servicio que lo recibe no consulta la base de identidad. */
public record UsuarioDelToken(UsuarioId usuarioId, String rol, String nombres) implements UsuarioAutenticado {
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + rol));
    }
}
