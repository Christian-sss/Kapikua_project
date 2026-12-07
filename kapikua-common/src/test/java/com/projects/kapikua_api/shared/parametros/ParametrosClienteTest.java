package com.projects.kapikua_api.shared.parametros;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ParametrosClienteTest {
    static final LocalDate HOY = LocalDate.of(2026, 12, 6);
    static final String URL = "http://cumplimiento:8085/internal/parametros/vigentes?fecha=2026-12-06";
    static final String TABLA = "{\"UIT\":5500.0000,\"TOPE_OPERACION_UIT\":0.6000}";

    /** Reloj que se puede adelantar para probar el vencimiento de la caché. */
    static class RelojMutable extends Clock {
        Instant ahora = Instant.parse("2026-12-06T12:00:00Z");

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return ahora; }
    }

    private MockRestServiceServer servidor;
    private RelojMutable reloj;
    private ParametrosCliente parametros;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        reloj = new RelojMutable();
        parametros = new ParametrosCliente(new ClienteInterno(builder, "http://cumplimiento:8085", "tok"), reloj);
    }

    @Test
    void leeLosVigentesDeCumplimientoConElTokenInterno() {
        servidor.expect(requestTo(URL)).andExpect(method(HttpMethod.GET)).andExpect(header("X-Internal-Token", "tok"))
                .andRespond(withSuccess(TABLA, MediaType.APPLICATION_JSON));

        var vigentes = parametros.vigentes(HOY);

        assertThat(vigentes).containsEntry("UIT", new BigDecimal("5500.0000")).hasSize(2);
        assertThat(parametros.valorVigente("TOPE_OPERACION_UIT", HOY))
                .isEqualTo(Result.ok(new BigDecimal("0.6000")));
        servidor.verify();
    }

    @Test
    void guardaLaTablaCincoMinutosYLuegoVuelveAPreguntar() {
        servidor.expect(ExpectedCount.times(2), requestTo(URL))
                .andRespond(withSuccess(TABLA, MediaType.APPLICATION_JSON));

        parametros.vigentes(HOY);
        reloj.ahora = reloj.ahora.plus(ParametrosCliente.VIGENCIA_CACHE).minusSeconds(1);
        parametros.vigentes(HOY);             // sigue en caché: no hay segunda llamada todavía
        reloj.ahora = reloj.ahora.plusSeconds(1);
        parametros.valorVigente("UIT", HOY);  // venció: consulta de nuevo

        servidor.verify();
        assertThat(ParametrosCliente.VIGENCIA_CACHE).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void cadaFechaTieneSuPropiaCache() {
        servidor.expect(requestTo(URL)).andRespond(withSuccess(TABLA, MediaType.APPLICATION_JSON));
        servidor.expect(requestTo("http://cumplimiento:8085/internal/parametros/vigentes?fecha=2026-01-15"))
                .andRespond(withSuccess("{\"UIT\":5350.0000}", MediaType.APPLICATION_JSON));

        assertThat(parametros.vigentes(HOY)).hasSize(2);
        assertThat(parametros.vigentes(LocalDate.of(2026, 1, 15))).containsEntry("UIT", new BigDecimal("5350.0000"));
        servidor.verify();
    }

    @Test
    void unCodigoQueNoVieneEsNoVigente() {
        servidor.expect(requestTo(URL)).andRespond(withSuccess(TABLA, MediaType.APPLICATION_JSON));

        assertThat(parametros.valorVigente("NO_EXISTE", HOY))
                .isEqualTo(Result.err(new ParametroError.NoVigente("NO_EXISTE", HOY)));
    }

    @Test
    void sinRespuestaDeCumplimientoValorVigenteDevuelveErrorYNoGuardaNada() {
        servidor.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        servidor.expect(requestTo(URL)).andRespond(withSuccess(TABLA, MediaType.APPLICATION_JSON));

        assertThat(parametros.valorVigente("UIT", HOY)).isInstanceOfSatisfying(Result.Err.class,
                e -> assertThat(e.error()).isInstanceOf(ParametroError.ServicioNoDisponible.class));
        assertThat(parametros.vigentes(HOY)).hasSize(2);   // la falla no quedó en la caché
        servidor.verify();
    }

    @Test
    void sinRespuestaDeCumplimientoVigentesLanzaUnEstadoIlegalParaQueLosAdaptadoresLoTraduzcan() {
        servidor.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> parametros.vigentes(HOY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("parámetros vigentes");
    }
}
