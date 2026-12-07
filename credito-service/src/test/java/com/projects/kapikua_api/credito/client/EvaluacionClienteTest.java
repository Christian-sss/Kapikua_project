package com.projects.kapikua_api.credito.client;

import com.projects.kapikua_api.credito.dto.Destino;
import com.projects.kapikua_api.credito.dto.NivelCliente;
import com.projects.kapikua_api.credito.dto.ResultadoEvaluacion;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Lo que créditos le pide a evaluacion-service por REST interno y cómo traduce sus respuestas. */
class EvaluacionClienteTest {
    private static final String EVALUACION = """
            {"evaluacionId":77,"usuarioId":{"valor":5},"recomendacion":"APTO_CON_AJUSTE","score":640,
             "condiciones":{"monto":{"valor":425.00},"cuotas":8,"tea":95.00,"cuota":{"valor":62.10},"porcentajeRetencion":10},
             "montoConAval":{"valor":850.00},"motivo":"Ajustamos el monto a tu capacidad de pago.",
             "fecha":"2026-12-07T10:15:30-05:00"}""";

    private MockRestServiceServer servidor;
    private EvaluacionCliente cliente;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        cliente = new EvaluacionCliente(new ClienteInterno(builder, "http://evaluacion", "secreto"));
    }

    private static <T> T ok(Result<T, ErrorCredito> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<T, ErrorCredito>) r).valor();
    }

    private static ErrorCredito err(Result<?, ErrorCredito> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<?, ErrorCredito>) r).error();
    }

    @Test
    void evaluaLaSolicitudYLeeLaRecomendacion() {
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(ClienteInterno.CABECERA_TOKEN, "secreto"))
                .andExpect(jsonPath("$.usuarioId").value(5))
                .andExpect(jsonPath("$.solicitud.monto.valor").value(3000.0))
                .andExpect(jsonPath("$.solicitud.cuotas").value(8))
                .andExpect(jsonPath("$.solicitud.destino").value("CAPITAL_TRABAJO"))
                .andRespond(withSuccess(EVALUACION, MediaType.APPLICATION_JSON));

        ResultadoEvaluacion ev = ok(cliente.evaluar(new UsuarioId(5L), Dinero.de("3000"), 8, Destino.CAPITAL_TRABAJO));

        assertThat(ev.evaluacionId()).isEqualTo(77L);
        assertThat(ev.recomendacion()).isEqualTo("APTO_CON_AJUSTE");
        assertThat(ev.esApta()).isTrue();
        assertThat(ev.ofreceAval()).isTrue();
        assertThat(ev.condiciones().monto()).isEqualTo(Dinero.de("425"));
        assertThat(ev.condiciones().tea()).isEqualByComparingTo("95");
        assertThat(ev.condiciones().porcentajeRetencion()).isEqualTo(10);
        assertThat(ev.montoConAval()).contains(Dinero.de("850"));
        assertThat(ev.condicionesElegidas(true).monto()).isEqualTo(Dinero.de("850"));
        assertThat(ev.fecha().toInstant()).isEqualTo(OffsetDateTime.parse("2026-12-07T10:15:30-05:00").toInstant());
        servidor.verify();
    }

    @Test
    void siNoHayOfertaLaRespuestaTraeCondicionesVacias() {
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones")).andRespond(withSuccess("""
                {"evaluacionId":78,"usuarioId":{"valor":5},"recomendacion":"NO_APTO","score":null,
                 "condiciones":{"monto":{"valor":0.00},"cuotas":0,"tea":0.00,"cuota":{"valor":0.00},"porcentajeRetencion":0},
                 "montoConAval":null,"motivo":"Clasificación DEFICIENTE","fecha":"2026-12-07T10:15:30-05:00"}""",
                MediaType.APPLICATION_JSON));

        ResultadoEvaluacion ev = ok(cliente.evaluar(new UsuarioId(5L), Dinero.de("1000"), 8, Destino.OTRO));

        assertThat(ev.esApta()).isFalse();
        assertThat(ev.ofreceAval()).isFalse();
    }

    @Test
    void unaReglaQueNoSeCumpleLlegaConSuMensaje() {
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY).contentType(MediaType.TEXT_PLAIN)
                        .body("Debes autorizar el uso de los datos de tu billetera para evaluar tu crédito."));

        assertThat(err(cliente.evaluar(new UsuarioId(5L), Dinero.de("1000"), 8, Destino.OTRO)))
                .isEqualTo(new ErrorCredito.NoSePudoEvaluar(
                        "Debes autorizar el uso de los datos de tu billetera para evaluar tu crédito."));
    }

    @Test
    void siEvaluacionNoRespondeSeAvisaQueNoSePudoEvaluar() {
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        var error = err(cliente.evaluar(new UsuarioId(5L), Dinero.de("1000"), 8, Destino.OTRO));

        assertThat(error).isInstanceOf(ErrorCredito.NoSePudoEvaluar.class);
        assertThat(error.mensaje()).contains("no está disponible");
    }

    @Test
    void elAvalQueCalificaNoDevuelveNadaYElQueNoCalificaEsAvalNoCalifica() {
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones/aval"))
                .andExpect(content().json("{\"avalId\":8}"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        assertThat(cliente.evaluarAval(new UsuarioId(8L)).esOk()).isTrue();

        servidor.reset();
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones/aval"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY).body("Esa persona no puede ser tu aval. Designa a otra."));
        assertThat(err(cliente.evaluarAval(new UsuarioId(9L)))).isInstanceOf(ErrorCredito.AvalNoCalifica.class);

        servidor.reset();
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones/aval")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThat(err(cliente.evaluarAval(new UsuarioId(9L)))).isInstanceOf(ErrorCredito.NoSePudoEvaluar.class);
    }

    @Test
    void consultaUnaEvaluacionPorId() {
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones/77"))
                .andRespond(withSuccess(EVALUACION, MediaType.APPLICATION_JSON));
        assertThat(cliente.evaluacion(77L)).hasValueSatisfying(e -> assertThat(e.score()).isEqualTo(640));

        servidor.reset();
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones/99")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(cliente.evaluacion(99L)).isEmpty();

        servidor.reset();
        servidor.expect(requestTo("http://evaluacion/internal/evaluaciones/98")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> cliente.evaluacion(98L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void leeElNivelConSuEscalera() {
        servidor.expect(requestTo("http://evaluacion/internal/clientes/5/nivel")).andRespond(withSuccess("""
                {"nivel":1,"nivelMaximo":4,"porcentajeCapacidad":25,"cuotasMinimas":4,"maxCuotas":8,"tea":95.00,
                 "creditosPagadosEnNivel":0,"creditosParaSubir":1,"ofreceAval":true,"bloqueado":false,
                 "usoMinimo":{"dias":200,"diasRequeridos":30,"semanasConCobros":12,"semanasRequeridas":3,
                              "cobros":60,"cobrosRequeridos":20,"promedioSemanal":{"valor":1500.00}},
                 "siguiente":{"nivel":2,"porcentajeCapacidad":35,"maxCuotas":12,"tea":90.00,"ofreceAval":true},
                 "escalones":[{"nivel":0,"porcentajeCapacidad":100,"porcentajeSinAval":100,"maxCuotas":4,"tea":95,
                               "ofreceAval":true,"topeSinAval":{"valor":150.00},"topeConAval":{"valor":300.00},
                               "creditosParaLlegar":0}]}""", MediaType.APPLICATION_JSON));

        NivelCliente n = ok(cliente.nivel(new UsuarioId(5L)));

        assertThat(n.nivel()).isEqualTo(1);
        assertThat(n.cuotasMinimas()).isEqualTo(4);
        assertThat(n.maxCuotas()).isEqualTo(8);
        assertThat(n.tea()).isEqualByComparingTo("95");
        assertThat(n.usoMinimo().cumple()).isTrue();
        assertThat(n.siguiente().nivel()).isEqualTo(2);
        assertThat(n.escalones()).singleElement().satisfies(e -> {
            assertThat(e.esArranque()).isTrue();
            assertThat(e.topeConAval()).isEqualTo(Dinero.de("300"));
        });
    }
}
