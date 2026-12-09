package com.projects.kapikua_api.identidad.application.port.in;

import java.time.LocalDate;

/**
 * Lo que pide quien se registra (CU-01). Los nombres y apellidos se contrastan con RENIEC; si llegan vacíos se usan los
 * que devuelva RENIEC.
 */
public record SolicitudRegistro(
        String dni,
        LocalDate fechaNacimiento,
        String nombres,
        String apellidos,
        String correo,
        String celular,
        String nombreNegocio,
        String contrasena,
        boolean aceptaTerminos
) {
    @Override
    public String toString() {
        return "SolicitudRegistro[dni=****, correo=" + correo + ", contrasena=****]";
    }
}
