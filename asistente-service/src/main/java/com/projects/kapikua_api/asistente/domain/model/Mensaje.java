package com.projects.kapikua_api.asistente.domain.model;

import java.time.OffsetDateTime;

/**
 * Un mensaje de la conversación. El texto del cliente es dato, nunca instrucción para el sistema. {@code tarjeta} es el
 * componente fijo con cifras de los servicios (solo en respuestas del asistente; puede ser nula) y nunca se envía al
 * proveedor del modelo.
 */
public record Mensaje(RolMensaje rol, String texto, OffsetDateTime fecha, Tarjeta tarjeta) {
    public Mensaje {
        if (rol == null || texto == null || texto.isBlank() || fecha == null) {
            throw new IllegalArgumentException("Mensaje incompleto");
        }
        if (tarjeta != null && rol == RolMensaje.CLIENTE) throw new IllegalArgumentException("El cliente no envía tarjetas");
    }

    public Mensaje(RolMensaje rol, String texto, OffsetDateTime fecha) {
        this(rol, texto, fecha, null);
    }

    public static Mensaje delCliente(String texto, OffsetDateTime fecha) {
        return new Mensaje(RolMensaje.CLIENTE, texto, fecha);
    }

    public static Mensaje delAsistente(String texto, OffsetDateTime fecha) {
        return new Mensaje(RolMensaje.ASISTENTE, texto, fecha);
    }

    public static Mensaje delAsistente(String texto, OffsetDateTime fecha, Tarjeta tarjeta) {
        return new Mensaje(RolMensaje.ASISTENTE, texto, fecha, tarjeta);
    }

    public boolean esDelCliente() {
        return rol == RolMensaje.CLIENTE;
    }
}
