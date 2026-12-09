package com.projects.kapikua_api.cumplimiento.application.port.out;

import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

/** Lo que Cumplimiento necesita de Identidad: el nombre y el DNI enmascarado de una persona. */
public interface DatosClientePort {
    Optional<DatosCliente> cliente(UsuarioId usuarioId);

    record DatosCliente(String nombre, String dniEnmascarado) {}
}
