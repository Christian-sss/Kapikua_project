package com.projects.kapikua_api.asistente.domain.model;

import java.util.List;

/**
 * El componente fijo de la pantalla (ADR-22): cifras y fechas que vienen de los servicios dueños del dato, no del texto
 * del modelo. {@code enlace} y {@code nota} pueden ser nulos.
 */
public record Tarjeta(String titulo, List<Dato> datos, String enlace, String textoEnlace, String nota) {
    public record Dato(String etiqueta, String valor) {}

    public Tarjeta {
        if (titulo == null || titulo.isBlank()) throw new IllegalArgumentException("La tarjeta necesita título");
        datos = datos == null ? List.of() : List.copyOf(datos);
        if (enlace != null && (!enlace.startsWith("/") || enlace.startsWith("//"))) {
            throw new IllegalArgumentException("El enlace debe ser una ruta de Kapikua");
        }
    }
}
