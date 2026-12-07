package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static com.projects.kapikua_api.credito.model.OfertasDePrueba.AHORA;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.LIMA;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.en;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Estados de la saga del desembolso (fase 7): PENDIENTE_DESEMBOLSO hasta que billetera abona, ANULADO si lo rechaza. */
class PrestamoDesembolsoTest {
    private static final ConstanciaAceptacion CONSTANCIA = new ConstanciaAceptacion(AHORA, "x", "HR-1.0");

    private static Prestamo pendiente(Oferta oferta) {
        return Prestamo.pendienteDeDesembolso(oferta, "EFA-C-1", 10, CONSTANCIA);
    }

    private static <T> ErrorCredito err(Result<T, ErrorCredito> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<T, ErrorCredito>) r).error();
    }

    @Test
    void pendienteNoTieneCuotasNiFechaYNoEsActivo() {
        var p = pendiente(aceptada(99L));

        assertThat(p.getEstado()).isEqualTo("PENDIENTE_DESEMBOLSO");
        assertThat(p.estaPendienteDeDesembolso()).isTrue();
        assertThat(p.estaActivo()).isFalse();
        assertThat(p.getCuotas()).isEmpty();
        assertThat(p.getFechaDesembolso()).isNull();
        assertThat(p.referenciaDesembolso()).isEqualTo("DES-EFA-C-1");
    }

    @Test
    void sinOfertaAceptadaNoHayPrestamo() {
        assertThatThrownBy(() -> pendiente(en("CONFIRMADA"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void pendienteNoSeCobraNiSePagaNiEntraEnMora() {
        var p = pendiente(aceptada(99L));

        assertThat(err(p.aplicarPago(List.of(), Dinero.de("10"), false, 1L, Origen.DEUDOR, false, LocalDate.of(2026, 11, 9), AHORA)))
                .isEqualTo(new ErrorCredito.DesembolsoPendiente());
        assertThat(err(p.verificarAnticipado(Dinero.de("10"), ModalidadPago.TOTAL))).isEqualTo(new ErrorCredito.DesembolsoPendiente());
        assertThat(err(p.marcarEnMora(AHORA))).isEqualTo(new ErrorCredito.DesembolsoPendiente());
    }

    @Test
    void alConfirmarQuedaVigenteConSuCronogramaDesdeElAbono() {
        var oferta = aceptada(99L);
        var p = pendiente(oferta);
        var abono = AHORA.plusDays(2);

        var cambio = p.confirmarDesembolso(oferta, abono, LIMA);

        assertThat(cambio).isInstanceOf(Result.Ok.class);
        assertThat(p.getEstado()).isEqualTo("VIGENTE");
        assertThat(p.estaActivo()).isTrue();
        assertThat(p.getFechaDesembolso()).isEqualTo(abono);
        assertThat(p.getCuotas()).hasSize(8);
        assertThat(p.getCuotas().getFirst().getFechaVencimiento()).isAfter(abono.toLocalDate());
    }

    @Test
    void noSeConfirmaDosVecesNiConOtraOferta() {
        var oferta = aceptada(99L);
        var p = pendiente(oferta);
        p.confirmarDesembolso(oferta, AHORA, LIMA);

        assertThat(err(p.confirmarDesembolso(oferta, AHORA, LIMA))).isEqualTo(new ErrorCredito.EstadoPrestamoInvalido("VIGENTE"));
        assertThat(err(p.anular("tarde", AHORA))).isEqualTo(new ErrorCredito.EstadoPrestamoInvalido("VIGENTE"));
        assertThatThrownBy(() -> pendiente(oferta).confirmarDesembolso(otraOferta(), AHORA, LIMA))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void alAnularQuedaSinCuotasYNoSeCobraNiSeReabre() {
        var oferta = aceptada(99L);
        var p = pendiente(oferta);

        assertThat(p.anular("Billetera bloqueada", AHORA)).isInstanceOf(Result.Ok.class);

        assertThat(p.getEstado()).isEqualTo("ANULADO");
        assertThat(p.estaActivo()).isFalse();
        assertThat(p.estaPendienteDeDesembolso()).isFalse();
        assertThat(p.getCuotas()).isEmpty();
        assertThat(err(p.confirmarDesembolso(oferta, AHORA, LIMA))).isEqualTo(new ErrorCredito.EstadoPrestamoInvalido("ANULADO"));
        assertThat(err(p.verificarAnticipado(Dinero.de("10"), ModalidadPago.TOTAL))).isEqualTo(new ErrorCredito.PrestamoNoEncontrado());
        assertThat(err(p.marcarEnMora(AHORA))).isEqualTo(new ErrorCredito.PrestamoNoEncontrado());
        assertThat(err(p.aplicarPago(List.of(), Dinero.de("10"), false, 1L, Origen.DEUDOR, false, LocalDate.of(2026, 11, 9), AHORA)))
                .isEqualTo(new ErrorCredito.PrestamoNoEncontrado());
    }

    @Test
    void desembolsarEnUnPasoSigueDandoUnPrestamoVigente() {
        var p = Prestamo.desembolsar(aceptada(99L), "EFA-C-1", 10, CONSTANCIA, AHORA, LIMA);
        assertThat(p.getEstado()).isEqualTo("VIGENTE");
        assertThat(p.getCuotas()).hasSize(8);
    }

    @Test
    void losEstadosNuevosSeLeenDeLaBase() {
        assertThat(EstadoPrestamo.desdeNombre("PENDIENTE_DESEMBOLSO").nombre()).isEqualTo("PENDIENTE_DESEMBOLSO");
        assertThat(EstadoPrestamo.desdeNombre("ANULADO").nombre()).isEqualTo("ANULADO");
    }

    private static Oferta otraOferta() {
        return aceptada(100L);
    }

    /** Una oferta ACEPTADA ya guardada (con id), como la lee la saga. */
    private static Oferta aceptada(Long id) {
        var o = en("ACEPTADA");
        return Oferta.reconstituir(id, o.getEvaluacionId(), o.getUsuarioId(), o.getCodigoSolicitudEfa(),
                o.getEstado(), o.getCondiciones(), null, o.getConAval(), o.getVigencia(), 0L, o.getAvales());
    }
}
