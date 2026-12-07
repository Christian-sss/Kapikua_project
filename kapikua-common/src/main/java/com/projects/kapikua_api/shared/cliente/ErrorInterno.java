package com.projects.kapikua_api.shared.cliente;

import com.projects.kapikua_api.shared.ErrorDominio;

/**
 * Falla de una llamada interna entre servicios. {@code RECHAZADO}: el otro servicio respondió 4xx (con su cuerpo en
 * {@code detalle}). {@code NO_DISPONIBLE}: 5xx, tiempo de espera agotado o sin conexión.
 */
public record ErrorInterno(Tipo tipo, int estado, String detalle) implements ErrorDominio {
    public enum Tipo { RECHAZADO, NO_DISPONIBLE }

    @Override
    public String codigo() {
        return tipo == Tipo.RECHAZADO ? "INTERNO_RECHAZADO" : "INTERNO_NO_DISPONIBLE";
    }

    @Override
    public String mensaje() {
        return tipo == Tipo.RECHAZADO
                ? "El servicio rechazó la solicitud (" + estado + ")"
                : "El servicio no está disponible, intente de nuevo en un momento";
    }
}
