package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RetiroTest {
    static final OffsetDateTime AHORA = OffsetDateTime.of(2026, 12, 5, 10, 0, 0, 0, ZoneOffset.ofHours(-5));
    static final Cci CCI = new Cci("00212345678901234567");
    static final CuentaDestino CUENTA = new CuentaDestino(3L, 1L, CCI, "BCP", "Ana", AHORA);

    static Retiro solicitado() {
        return Retiro.solicitar(1L, CUENTA, Dinero.de("200"), "ret-1", AHORA);
    }

    static ErrorBilletera error(Result<?, ErrorBilletera> r) {
        assertThat(r.esOk()).as("se esperaba un error").isFalse();
        return ((Result.Err<?, ErrorBilletera>) r).error();
    }

    @Test
    void pasaDeSolicitadoAEnProcesoYACompletado() {
        var r = solicitado();
        assertThat(r.getEstado()).isEqualTo("SOLICITADO");
        assertThat(r.getCuentaDestinoId()).isEqualTo(3L);
        assertThat(r.marcarEnProceso("BCO-1").esOk()).isTrue();
        assertThat(r.getEstado()).isEqualTo("EN_PROCESO");
        assertThat(r.marcarEnProceso("BCO-2").esOk()).as("reenvío con la misma referencia").isTrue();
        assertThat(r.getReferenciaBanco()).isEqualTo("BCO-1");
        assertThat(r.completar(9L, "BCO-1", AHORA.plusMinutes(3)).esOk()).isTrue();
        assertThat(r.getEstado()).isEqualTo("COMPLETADO");
        assertThat(r.estaAbierto()).isFalse();
        assertThat(r.getTransaccionId()).isEqualTo(9L);
    }

    @Test
    void unRetiroCerradoNoAdmiteOtraRespuesta() {
        var r = solicitado();
        r.completar(9L, null, AHORA);
        assertThat(error(r.revertir("tarde", AHORA))).isInstanceOf(ErrorBilletera.RetiroCerrado.class);
        assertThat(error(r.marcarEnProceso("BCO-1"))).isInstanceOf(ErrorBilletera.RetiroCerrado.class);
    }

    @Test
    void rn37SeRevierteConMotivoYSeDetectaElPlazoVencido() {
        var r = solicitado();
        assertThat(r.sinConfirmarDespuesDe(Duration.ofHours(24), AHORA.plusHours(23))).isFalse();
        assertThat(r.sinConfirmarDespuesDe(Duration.ofHours(24), AHORA.plusHours(24))).isTrue();
        assertThat(r.revertir(" ", AHORA).esOk()).isTrue();
        assertThat(r.getEstado()).isEqualTo("REVERTIDO");
        assertThat(r.getMotivo()).isEqualTo("Retiro no confirmado por el banco");
        assertThat(r.sinConfirmarDespuesDe(Duration.ofHours(24), AHORA.plusHours(30))).isFalse();
    }

    @Test
    void elCciTiene20DigitosYSeMuestraEnmascarado() {
        assertThat(Cci.de("002-1234 5678 9012 34567")).isEqualTo(Result.ok(CCI));
        assertThat(error(Cci.de("12345"))).isInstanceOf(ErrorBilletera.CciInvalido.class);
        assertThat(CCI.codigoBanco()).isEqualTo("002");
        assertThat(CCI.enmascarado()).isEqualTo("•••• 4567");
    }

    @Test
    void rn36ElRetiroExigeBilleteraActivaYSaldoRetirable() {
        var topes = new Topes(Dinero.de("3300"), Dinero.de("10450"), Dinero.de("15400"), Dinero.de("10450"));
        var b = Billetera.reconstituir(1L, new com.projects.kapikua_api.shared.UsuarioId(1L), new Celular("987654321"),
                null, Dinero.de("100"), Dinero.de("60"), "ACTIVA", null, AHORA, 0L);
        assertThat(TiposTransaccion.RETIRO.requiereCodigoDeUnUso()).isTrue();
        assertThat(TiposTransaccion.RETIRO.validarTopes(b, Dinero.de("40"), AcumuladoMensual.VACIO, topes).esOk()).isTrue();
        assertThat(error(TiposTransaccion.RETIRO.validarTopes(b, Dinero.de("40.01"), AcumuladoMensual.VACIO, topes)))
                .isInstanceOf(ErrorBilletera.SaldoInsuficiente.class);
        var retenida = Billetera.reconstituir(1L, new com.projects.kapikua_api.shared.UsuarioId(1L),
                new Celular("987654321"), null, Dinero.de("100"), Dinero.CERO, "RETENIDA", "orden", AHORA, 0L);
        assertThat(error(TiposTransaccion.RETIRO.validarTopes(retenida, Dinero.de("10"), AcumuladoMensual.VACIO, topes)))
                .isInstanceOf(ErrorBilletera.BilleteraRetenida.class);
    }
}
