package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class OfertaTest {
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final OffsetDateTime AHORA = OffsetDateTime.of(2026, 11, 9, 10, 0, 0, 0, ZoneOffset.ofHours(-5));
    private static final UsuarioId ANA = new UsuarioId(1L);
    private static final UsuarioId LUIS = new UsuarioId(2L);
    private static final UsuarioId ROSA = new UsuarioId(3L);
    private static final UsuarioId PEPE = new UsuarioId(4L);
    private static final Duration HORAS_48 = Duration.ofHours(48);
    private static final CondicionesCredito CONDICIONES = new CondicionesCredito(Dinero.de("800"), 8,
            new BigDecimal("95"), new BigDecimal("95"), Dinero.de("112.50"));

    /** Oferta de los niveles 0 a 2: el cliente elige con aval o sin aval. */
    private static Oferta nueva() {
        return Oferta.crear(10L, ANA, true, AHORA, LIMA, 7);
    }

    /** Oferta sin opción con aval (nivel 3 en adelante, o con aval que no mejora el monto). */
    private static Oferta sinOpcionDeAval() {
        return Oferta.crear(10L, ANA, false, AHORA, LIMA, 7);
    }

    private static ErrorCredito err(Result<?, ErrorCredito> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<?, ErrorCredito>) r).error();
    }

    private static CambioEstado cambio(Result<CambioEstado, ErrorCredito> resultado) {
        assertThat(resultado).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<CambioEstado, ErrorCredito>) resultado).valor();
    }

    @Test
    void naceEnPendienteEfaYVenceALosSieteDias() {
        var o = nueva();
        assertThat(o.getEstado()).isEqualTo("PENDIENTE_EFA");
        assertThat(o.getVigenteHasta()).isEqualTo(LocalDate.of(2026, 11, 16));

        assertThat(o.actualizarVencimientos(AHORA.plusDays(7), LIMA, HORAS_48)).isFalse();
        assertThat(o.actualizarVencimientos(LocalDate.of(2026, 11, 17).atStartOfDay(LIMA).toOffsetDateTime(), LIMA, HORAS_48))
                .isTrue();
        assertThat(o.getEstado()).isEqualTo("VENCIDA");
    }

    @Test
    void elAvalSoloSeInvitaSiLaOfertaLoOfreceYNoPuedeSerElDeudor() {
        assertThat(err(sinOpcionDeAval().designarAval(LUIS, 3, AHORA))).isInstanceOf(ErrorCredito.AvalNoRequerido.class);
        assertThat(err(nueva().designarAval(ANA, 3, AHORA))).isInstanceOf(ErrorCredito.AvalMismoDeudor.class);
    }

    @Test
    void unAvalEnCursoALaVezYNuncaDosVecesLaMismaPersona() {
        var o = nueva();
        assertThat(o.designarAval(LUIS, 3, AHORA)).isInstanceOf(Result.Ok.class);
        assertThat(err(o.designarAval(ROSA, 3, AHORA))).isInstanceOf(ErrorCredito.AvalEnCurso.class);

        o.responderAval(LUIS, false, 10, null, AHORA.plusHours(1));
        assertThat(err(o.designarAval(LUIS, 3, AHORA.plusHours(2)))).isInstanceOf(ErrorCredito.AvalYaInvitado.class);
        assertThat(o.designarAval(ROSA, 3, AHORA.plusHours(2))).isInstanceOf(Result.Ok.class);
    }

    @Test
    void comoMaximoTresAvalesPorSolicitud() {
        var o = nueva();
        for (var aval : new UsuarioId[]{LUIS, ROSA, PEPE}) {
            o.designarAval(aval, 3, AHORA);
            o.responderAval(aval, false, 10, null, AHORA.plusMinutes(5));
        }
        assertThat(err(o.designarAval(new UsuarioId(5L), 3, AHORA.plusHours(1))))
                .isEqualTo(new ErrorCredito.AvalesAgotados(3));
    }

    @Test
    void laInvitacionSinRespuestaVenceALas48Horas() {
        var o = nueva();
        o.designarAval(LUIS, 3, AHORA);
        assertThat(o.actualizarVencimientos(AHORA.plusHours(47), LIMA, HORAS_48)).isFalse();
        assertThat(o.actualizarVencimientos(AHORA.plusHours(48), LIMA, HORAS_48)).isTrue();
        assertThat(o.getAvales().getFirst().getEstado()).isEqualTo("RECHAZADO");
        assertThat(err(o.responderAval(LUIS, true, 10, "x", AHORA.plusHours(49))))
                .isInstanceOf(ErrorCredito.InvitacionNoEncontrada.class);
    }

    @Test
    void laInvitacionNoDuraMasQueLaOferta() {
        var o = nueva();
        var seisDiasDespues = AHORA.plusDays(6).plusHours(13);
        o.designarAval(LUIS, 3, seisDiasDespues);
        var finVigencia = o.finVigencia(LIMA);
        assertThat(o.getAvales().getFirst().venceEn(HORAS_48, finVigencia)).isEqualTo(finVigencia);
    }

    @Test
    void conAvalAceptadoQuedaListaParaLaEntidadAliada() {
        var o = nueva();
        assertThat(o.listaParaEfa()).isFalse();
        o.designarAval(LUIS, 3, AHORA);
        o.responderAval(LUIS, true, 8, "Chrome/Android", AHORA.plusHours(1));
        assertThat(o.listaParaEfa()).isTrue();
        assertThat(o.avalAceptado().orElseThrow().getPorcentajeRetencionAutorizado()).isEqualTo(8);
        assertThat(sinOpcionDeAval().listaParaEfa()).isTrue();
    }

    @Test
    void soloSeAceptaConfirmadaVigenteYConElAvalAceptado() {
        var o = nueva();
        assertThat(err(o.aceptar(AHORA, LIMA))).isInstanceOf(ErrorCredito.OfertaEstadoInvalido.class);

        o.designarAval(LUIS, 3, AHORA);
        o.responderAval(LUIS, true, 8, "x", AHORA);
        var confirmada = cambio(o.confirmar("EFA-S-1", CONDICIONES, AHORA));
        assertThat(confirmada.anterior()).isEqualTo("PENDIENTE_EFA");
        assertThat(confirmada.nuevo()).isEqualTo("CONFIRMADA");
        assertThat(err(o.aceptar(AHORA.plusDays(8), LIMA))).isInstanceOf(ErrorCredito.OfertaNoVigente.class);
        var fechaAceptacion = AHORA.plusDays(1);
        var aceptada = cambio(o.aceptar(fechaAceptacion, LIMA));
        assertThat(aceptada.anterior()).isEqualTo("CONFIRMADA");
        assertThat(aceptada.nuevo()).isEqualTo("ACEPTADA");
        assertThat(aceptada.fecha()).isEqualTo(fechaAceptacion);
        assertThat(o.getEstado()).isEqualTo("ACEPTADA");
        assertThat(err(o.vencer(AHORA.plusDays(8), LIMA))).isInstanceOf(ErrorCredito.OfertaEstadoInvalido.class);
        assertThat(o.getEstado()).isEqualTo("ACEPTADA");
    }

    @Test
    void quienEligioConAvalNoAceptaSinQueSuAvalAcepte() {
        var o = nueva();
        o.designarAval(LUIS, 3, AHORA);
        o.confirmar("EFA-S-2", CONDICIONES, AHORA);
        assertThat(err(o.aceptar(AHORA, LIMA))).isInstanceOf(ErrorCredito.AvalRequerido.class);
    }

    @Test
    void laEntidadAliadaPuedeDenegarConMotivo() {
        var o = nueva();
        var denegada = cambio(o.denegar("EFA-S-3", "Política interna", AHORA));
        assertThat(denegada.nuevo()).isEqualTo("DENEGADA");
        assertThat(denegada.motivo()).isEqualTo("Política interna");
        assertThat(o.getEstado()).isEqualTo("DENEGADA");
        assertThat(o.getMotivoDenegacion()).isEqualTo("Política interna");
        assertThat(err(o.confirmar("EFA-S-3", CONDICIONES, AHORA))).isInstanceOf(ErrorCredito.OfertaEstadoInvalido.class);
    }

    @Test
    void unaConfirmacionInvalidaDejaLaOfertaListaParaReintentar() {
        var o = sinOpcionDeAval();
        assertThat(err(o.confirmar("EFA-S-3", null, AHORA))).isInstanceOf(ErrorCredito.RespuestaEfaInvalida.class);
        assertThat(o.getEstado()).isEqualTo("PENDIENTE_EFA");
        assertThat(o.getCodigoSolicitudEfa()).isNull();
        assertThat(o.listaParaEfa()).isTrue();
        assertThat(o.confirmar("EFA-S-3", CONDICIONES, AHORA)).isInstanceOf(Result.Ok.class);
    }

    @Test
    void elClienteEligeSinAvalYLaOfertaVaALaEntidadAliada() {
        var o = nueva();
        assertThat(o.puedeElegir()).isTrue();
        assertThat(o.listaParaEfa()).isFalse();
        assertThat(o.elegirSinAval()).isInstanceOf(Result.Ok.class);
        assertThat(o.getConAval()).isFalse();
        assertThat(o.puedeElegir()).isFalse();
        assertThat(o.listaParaEfa()).isTrue();
        assertThat(err(o.designarAval(LUIS, 3, AHORA))).isInstanceOf(ErrorCredito.AvalNoRequerido.class);
    }

    @Test
    void conUnAvalPorResponderNoSePuedeCambiarASinAvalPeroSiDespuesDelRechazo() {
        var o = nueva();
        o.designarAval(LUIS, 3, AHORA);
        assertThat(o.eligioConAval()).isTrue();
        assertThat(o.puedeElegir()).isFalse();
        assertThat(err(o.elegirSinAval())).isInstanceOf(ErrorCredito.AvalEnCurso.class);

        o.responderAval(LUIS, false, 15, null, AHORA.plusHours(1));
        assertThat(o.puedeElegir()).isTrue();
        assertThat(o.elegirSinAval()).isInstanceOf(Result.Ok.class);
        assertThat(o.listaParaEfa()).isTrue();
    }

    @Test
    void loQuePagaElAvalQuedaComoDeudaQueElDeudorReembolsa() {
        var o = nueva();
        o.designarAval(LUIS, 3, AHORA);
        o.responderAval(LUIS, true, 15, "x", AHORA);
        o.escalarAval(15, 9, 15, AHORA.plusDays(20));
        assertThat(o.deudaConAval()).isEqualTo(Dinero.CERO);

        o.registrarPagoDeAval(Dinero.de("60"));
        assertThat(o.deudaConAval()).isEqualTo(Dinero.de("60"));
        assertThat(err(o.registrarReembolsoAval(Dinero.de("60.01")))).isInstanceOf(ErrorCredito.ReembolsoInvalido.class);
        assertThat(o.registrarReembolsoAval(Dinero.de("20"))).isEqualTo(Result.ok(Dinero.de("40")));

        o.liberarAval(AHORA.plusDays(30));
        assertThat(o.avalConDeuda()).isPresent();
        assertThat(o.registrarReembolsoAval(Dinero.de("40"))).isEqualTo(Result.ok(Dinero.CERO));
        assertThat(o.avalConDeuda()).isEmpty();
        var aval = o.getAvales().getFirst();
        assertThat(aval.getMontoPagado()).isEqualTo(Dinero.de("60"));
        assertThat(aval.getMontoReembolsado()).isEqualTo(Dinero.de("60"));
        assertThat(err(o.registrarReembolsoAval(Dinero.de("1")))).isInstanceOf(ErrorCredito.SinDeudaConAval.class);
    }

    @Test
    void elAvalAceptadoSeActivaUnaVezYElLiberadoEsFinal() {
        var a = Aval.invitar(ANA, LUIS, AHORA);
        assertThat(err(a.activar(AHORA))).isInstanceOf(ErrorCredito.AvalEstadoInvalido.class);
        assertThat(cambio(a.aceptar(10, "Chrome", AHORA.plusHours(1))).nuevo()).isEqualTo("ACEPTADO");
        var activacion = AHORA.plusDays(15);
        assertThat(cambio(a.activar(activacion)).nuevo()).isEqualTo("ACTIVADO");
        assertThat(err(a.activar(activacion.plusDays(1)))).isInstanceOf(ErrorCredito.AvalEstadoInvalido.class);
        assertThat(a.getFechaActivacion()).isEqualTo(activacion);
        assertThat(cambio(a.liberar(activacion.plusDays(2))).nuevo()).isEqualTo("LIBERADO");
        assertThat(err(a.liberar(activacion.plusDays(3)))).isInstanceOf(ErrorCredito.AvalEstadoInvalido.class);
        assertThat(a.tieneGarantia()).isFalse();
    }

    @Test
    void elPrestamoNaceVigenteConSuCronogramaYElCargoAutorizado() {
        var o = nueva();
        o.confirmar("EFA-S-4", CONDICIONES, AHORA);
        o.aceptar(AHORA, LIMA);
        var oferta = Oferta.reconstituir(99L, o.getEvaluacionId(), o.getUsuarioId(), o.getCodigoSolicitudEfa(),
                o.getEstado(), o.getCondiciones(), null, o.getConAval(), o.getVigencia(), 0L, o.getAvales());
        var p = Prestamo.desembolsar(oferta, "EFA-C-1", 8, new ConstanciaAceptacion(AHORA, "Chrome", "HR-1.0"), AHORA, LIMA);

        assertThat(p.getEstado()).isEqualTo("VIGENTE");
        assertThat(p.getCuotas()).hasSize(8);
        assertThat(p.capitalPendiente()).isEqualTo(Dinero.de("800"));
        assertThat(p.isCargoAutorizado()).isTrue();
        assertThat(p.getFechaAutorizacionCargo()).isEqualTo(AHORA);
        assertThat(p.getCodigoEntidad()).isEqualTo("AYNI_SUR");
        assertThat(p.getId()).isNull();
        assertThat(p.getCodigoCreditoEfa()).isEqualTo("EFA-C-1");
        assertThat(p.getOfertaId()).isEqualTo(99L);
        assertThat(p.getMonto()).isEqualTo(Dinero.de("800"));
        assertThat(p.pagosNuevos()).isEmpty();
    }
}
