package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;

/**
 * Estados de una recarga (ADR-02): PENDIENTE hasta que llega el depósito; CONFIRMADA cuando se acredita; VENCIDA si
 * no se pagó a tiempo. Una VENCIDA sin depósito todavía puede confirmarse si el pago llega tarde (RN-34).
 */
sealed interface EstadoRecarga {
    EstadoRecarga PENDIENTE = new Pendiente();
    EstadoRecarga CONFIRMADA = new Confirmada();
    EstadoRecarga VENCIDA = new Vencida();

    String nombre();

    /** Si la recarga todavía puede recibir un depósito. */
    Result<Void, ErrorBilletera> admiteDeposito();

    Result<EstadoRecarga, ErrorBilletera> vencer();

    static EstadoRecarga desdeNombre(String nombre) {
        return switch (nombre) {
            case "PENDIENTE" -> PENDIENTE;
            case "CONFIRMADA" -> CONFIRMADA;
            case "VENCIDA" -> VENCIDA;
            default -> throw new IllegalArgumentException("Estado de recarga desconocido: " + nombre);
        };
    }

    record Pendiente() implements EstadoRecarga {
        public String nombre() { return "PENDIENTE"; }

        public Result<Void, ErrorBilletera> admiteDeposito() { return Result.ok(); }

        public Result<EstadoRecarga, ErrorBilletera> vencer() { return Result.ok(VENCIDA); }
    }

    record Confirmada() implements EstadoRecarga {
        public String nombre() { return "CONFIRMADA"; }

        public Result<Void, ErrorBilletera> admiteDeposito() {
            return Result.err(new ErrorBilletera.RecargaCerrada(nombre()));
        }

        public Result<EstadoRecarga, ErrorBilletera> vencer() {
            return Result.err(new ErrorBilletera.RecargaCerrada(nombre()));
        }
    }

    record Vencida() implements EstadoRecarga {
        public String nombre() { return "VENCIDA"; }

        public Result<Void, ErrorBilletera> admiteDeposito() { return Result.ok(); }

        public Result<EstadoRecarga, ErrorBilletera> vencer() {
            return Result.err(new ErrorBilletera.RecargaCerrada(nombre()));
        }
    }
}
