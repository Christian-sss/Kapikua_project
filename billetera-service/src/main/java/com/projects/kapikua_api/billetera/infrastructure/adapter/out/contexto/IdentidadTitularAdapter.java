package com.projects.kapikua_api.billetera.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.billetera.application.port.out.IdentidadTitular;

import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Component;

@Component
class IdentidadTitularAdapter implements IdentidadTitular {
    private final ClienteIdentidad identidad;

    IdentidadTitularAdapter(ClienteIdentidad identidad) {
        this.identidad = identidad;
    }

    @Override
    public String nombreEnmascarado(UsuarioId usuarioId) {
        return identidad.nombreEnmascarado(usuarioId);
    }

    @Override
    public String dni(UsuarioId usuarioId) {
        return identidad.porId(usuarioId).map(datos -> datos.dni())
                .orElseThrow(() -> new IllegalStateException("Usuario sin identidad: " + usuarioId));
    }
}
