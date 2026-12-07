package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Result;

import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * Saga del desembolso (CU-10): la oferta ya está ACEPTADA y la Financiera dio el código del crédito, pero billetera aún
 * no abona. No tiene cuotas ni se cobra; pasa a VIGENTE cuando billetera abona o a ANULADO si lo rechaza.
 */
final class PrestamoPendienteDesembolso extends EstadoPrestamo {
    PrestamoPendienteDesembolso() {
        super("PENDIENTE_DESEMBOLSO");
    }

    @Override
    boolean estaActivo() { return false; }

    @Override
    boolean estaPendienteDeDesembolso() { return true; }

    @Override
    Result<Void, ErrorCredito> verificarCobro() {
        return Result.err(new ErrorCredito.DesembolsoPendiente());
    }

    @Override
    Result<Void, ErrorCredito> verificarAnticipado(Prestamo prestamo) {
        return Result.err(new ErrorCredito.DesembolsoPendiente());
    }

    @Override
    Result<CambioEstado, ErrorCredito> marcarEnMora(Prestamo prestamo, OffsetDateTime ahora) {
        return Result.err(new ErrorCredito.DesembolsoPendiente());
    }

    @Override
    Result<CambioEstado, ErrorCredito> confirmarDesembolso(Prestamo prestamo, CondicionesCredito condiciones,
                                                         OffsetDateTime ahora, ZoneId zona) {
        return Result.ok(prestamo.registrarDesembolso(condiciones, ahora, zona));
    }

    @Override
    Result<CambioEstado, ErrorCredito> anular(Prestamo prestamo, String motivo, OffsetDateTime ahora) {
        return Result.ok(prestamo.cambiarEstado(ANULADO, motivo, ahora));
    }
}
