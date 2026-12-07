package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Result;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Map;

abstract sealed class EstadoPrestamo
        permits PrestamoPendienteDesembolso, PrestamoVigente, PrestamoEnMora, PrestamoPagado, PrestamoAnulado {
    static final EstadoPrestamo PENDIENTE_DESEMBOLSO = new PrestamoPendienteDesembolso();
    static final EstadoPrestamo VIGENTE = new PrestamoVigente();
    static final EstadoPrestamo EN_MORA = new PrestamoEnMora();
    static final EstadoPrestamo PAGADO = new PrestamoPagado();
    static final EstadoPrestamo ANULADO = new PrestamoAnulado();

    private static final Map<String, EstadoPrestamo> POR_NOMBRE = Map.of(
            PENDIENTE_DESEMBOLSO.nombre(), PENDIENTE_DESEMBOLSO, VIGENTE.nombre(), VIGENTE, EN_MORA.nombre(), EN_MORA,
            PAGADO.nombre(), PAGADO, ANULADO.nombre(), ANULADO);

    private final String nombre;

    EstadoPrestamo(String nombre) {
        this.nombre = nombre;
    }

    static EstadoPrestamo desdeNombre(String nombre) {
        var estado = POR_NOMBRE.get(nombre);
        if (estado == null) throw new IllegalArgumentException("Estado de préstamo desconocido: " + nombre);
        return estado;
    }

    final String nombre() { return nombre; }

    /** Se cobra y cuenta como el préstamo del cliente: VIGENTE o EN_MORA. */
    boolean estaActivo() { return !estaPagado(); }

    boolean estaPagado() { return false; }

    boolean estaPendienteDeDesembolso() { return false; }

    Result<Void, ErrorCredito> verificarCobro() {
        return Result.err(new ErrorCredito.PrestamoYaPagado());
    }

    Result<Void, ErrorCredito> verificarAnticipado(Prestamo prestamo) {
        return Result.err(new ErrorCredito.PrestamoYaPagado());
    }

    Result<CambioEstado, ErrorCredito> marcarEnMora(Prestamo prestamo, OffsetDateTime ahora) {
        return Result.err(new ErrorCredito.PrestamoYaPagado());
    }

    final Result<CambioEstado, ErrorCredito> cerrar(Prestamo prestamo, OffsetDateTime ahora) {
        return verificarCobro().flatMap(ignorado -> prestamo.cerrarSiSaldado(ahora));
    }

    void ponerAlDia(Prestamo prestamo, OffsetDateTime ahora) {}

    /** Saga del desembolso: billetera abonó; solo vale desde PENDIENTE_DESEMBOLSO. */
    Result<CambioEstado, ErrorCredito> confirmarDesembolso(Prestamo prestamo, CondicionesCredito condiciones,
                                                         OffsetDateTime ahora, ZoneId zona) {
        return Result.err(new ErrorCredito.EstadoPrestamoInvalido(nombre));
    }

    /** Saga del desembolso: billetera rechazó el abono; solo vale desde PENDIENTE_DESEMBOLSO. */
    Result<CambioEstado, ErrorCredito> anular(Prestamo prestamo, String motivo, OffsetDateTime ahora) {
        return Result.err(new ErrorCredito.EstadoPrestamoInvalido(nombre));
    }
}
