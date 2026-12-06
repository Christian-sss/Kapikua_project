package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;

/**
 * Estados de un retiro (ADR-02 y ADR-03): SOLICITADO al registrarse con la orden en la bandeja; EN_PROCESO cuando el
 * banco recibió la orden; COMPLETADO cuando el banco confirma; REVERTIDO si la rechaza o no confirma a tiempo.
 */
sealed interface EstadoRetiro {
    EstadoRetiro SOLICITADO = new Abierto("SOLICITADO");
    EstadoRetiro EN_PROCESO = new Abierto("EN_PROCESO");
    EstadoRetiro COMPLETADO = new Cerrado("COMPLETADO");
    EstadoRetiro REVERTIDO = new Cerrado("REVERTIDO");

    String nombre();

    /** Si el retiro todavía puede recibir la respuesta del banco. */
    Result<Void, ErrorBilletera> admiteRespuesta();

    static EstadoRetiro desdeNombre(String nombre) {
        return switch (nombre) {
            case "SOLICITADO" -> SOLICITADO;
            case "EN_PROCESO" -> EN_PROCESO;
            case "COMPLETADO" -> COMPLETADO;
            case "REVERTIDO" -> REVERTIDO;
            default -> throw new IllegalArgumentException("Estado de retiro desconocido: " + nombre);
        };
    }

    record Abierto(String nombre) implements EstadoRetiro {
        public Result<Void, ErrorBilletera> admiteRespuesta() { return Result.ok(); }
    }

    record Cerrado(String nombre) implements EstadoRetiro {
        public Result<Void, ErrorBilletera> admiteRespuesta() {
            return Result.err(new ErrorBilletera.RetiroCerrado(nombre));
        }
    }
}
