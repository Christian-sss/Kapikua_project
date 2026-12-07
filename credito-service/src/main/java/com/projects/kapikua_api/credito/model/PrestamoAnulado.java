package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Result;

import java.time.OffsetDateTime;

/**
 * Saga del desembolso (CU-10): billetera rechazó el abono y se compensó (se avisó la anulación a la Financiera). Es
 * final: no tiene cuotas, no se cobra y no cuenta como préstamo activo.
 */
final class PrestamoAnulado extends EstadoPrestamo {
    PrestamoAnulado() {
        super("ANULADO");
    }

    @Override
    boolean estaActivo() { return false; }

    @Override
    Result<Void, ErrorCredito> verificarCobro() {
        return Result.err(new ErrorCredito.PrestamoNoEncontrado());
    }

    @Override
    Result<Void, ErrorCredito> verificarAnticipado(Prestamo prestamo) {
        return Result.err(new ErrorCredito.PrestamoNoEncontrado());
    }

    @Override
    Result<CambioEstado, ErrorCredito> marcarEnMora(Prestamo prestamo, OffsetDateTime ahora) {
        return Result.err(new ErrorCredito.PrestamoNoEncontrado());
    }
}
