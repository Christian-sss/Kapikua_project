package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.cumplimiento.application.port.out.DatosClientePort;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Lo que Cumplimiento pide a Identidad (identidad-service) por REST interno: nombre y DNI enmascarado. */
@Component
class DatosClienteAdapter implements DatosClientePort {
    private final ClienteIdentidad identidad;

    DatosClienteAdapter(ClienteIdentidad identidad) {
        this.identidad = identidad;
    }

    @Override
    public Optional<DatosCliente> cliente(UsuarioId usuarioId) {
        return identidad.porId(usuarioId).map(u -> new DatosCliente(u.nombres() + " " + u.apellidos(), u.dniEnmascarado()));
    }
}
