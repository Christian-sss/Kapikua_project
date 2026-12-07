package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RecargaTest {
    static final OffsetDateTime AHORA = OffsetDateTime.of(2026, 12, 5, 10, 0, 0, 0, ZoneOffset.ofHours(-5));

    static Recarga pendiente() {
        return Recarga.solicitar(1L, Dinero.de("50"), "ref-1", "1234567890", AHORA.plusHours(24), AHORA);
    }

    static ErrorBilletera error(Result<?, ErrorBilletera> r) {
        assertThat(r.esOk()).as("se esperaba un error").isFalse();
        return ((Result.Err<?, ErrorBilletera>) r).error();
    }

    @Test
    void nacePendienteYSeConfirmaConLaTransaccionYLaReferenciaDelProveedor() {
        var r = pendiente();
        assertThat(r.estaPendiente()).isTrue();
        assertThat(r.confirmar(7L, "RED-1", AHORA.plusHours(1)).esOk()).isTrue();
        assertThat(r.getEstado()).isEqualTo("CONFIRMADA");
        assertThat(r.getTransaccionId()).isEqualTo(7L);
        assertThat(r.getReferenciaProveedor()).isEqualTo("RED-1");
        assertThat(r.getFechaCierre()).isEqualTo(AHORA.plusHours(1));
    }

    @Test
    void unaRecargaConfirmadaNoAdmiteOtroDeposito() {
        var r = pendiente();
        r.confirmar(7L, "RED-1", AHORA);
        assertThat(error(r.confirmar(8L, "RED-2", AHORA))).isInstanceOf(ErrorBilletera.RecargaCerrada.class);
        assertThat(error(r.registrarParaDevolucion("RED-2", AHORA))).isInstanceOf(ErrorBilletera.RecargaCerrada.class);
    }

    @Test
    void rn34ElDepositoQueNoCabeQuedaVencidoYPorDevolver() {
        var r = pendiente();
        assertThat(r.registrarParaDevolucion("RED-1", AHORA).esOk()).isTrue();
        assertThat(r.getEstado()).isEqualTo("VENCIDA");
        assertThat(r.isPorDevolver()).isTrue();
        assertThat(error(r.confirmar(7L, "RED-1", AHORA))).isInstanceOf(ErrorBilletera.RecargaCerrada.class);
    }

    @Test
    void venceSoloDespuesDeSuPlazoYAunAsiAceptaElPagoTardio() {
        var r = pendiente();
        assertThat(r.vencer(AHORA.plusHours(23)).esOk()).isFalse();
        assertThat(r.vencer(AHORA.plusHours(24)).esOk()).isTrue();
        assertThat(r.getEstado()).isEqualTo("VENCIDA");
        assertThat(r.confirmar(7L, "RED-1", AHORA.plusHours(30)).esOk()).isTrue();
        assertThat(r.getEstado()).isEqualTo("CONFIRMADA");
    }

    @Test
    void laReferenciaEsObligatoriaYCorta() {
        assertThat(Recarga.referenciaValida("abc")).isTrue();
        assertThat(Recarga.referenciaValida(" ")).isFalse();
        assertThat(Recarga.referenciaValida("x".repeat(41))).isFalse();
    }
}
