package com.projects.kapikua_api.identidad.infrastructure.config;

import com.projects.kapikua_api.identidad.application.port.in.UsuarioSesion;
import com.projects.kapikua_api.shared.UsuarioAutenticado;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;

public class SecurityUser implements UsuarioAutenticado {
    private final UsuarioId usuarioId;
    private final String nombres;
    private final String rol;

    public SecurityUser(UsuarioSesion usuario) {
        this.usuarioId = usuario.usuarioId();
        this.nombres = usuario.nombres();
        this.rol = usuario.rol().name();
    }

    @Override
    public UsuarioId usuarioId() {
        return usuarioId;
    }

    public String nombres() {
        return nombres;
    }

    public String rol() {
        return rol;
    }

    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + rol));
    }

    @Override
    public String toString() {
        return "SecurityUser[usuarioId=" + usuarioId + ", rol=" + rol + "]";
    }
}
