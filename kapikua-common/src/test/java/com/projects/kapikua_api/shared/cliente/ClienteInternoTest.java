package com.projects.kapikua_api.shared.cliente;

import com.projects.kapikua_api.shared.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ClienteInternoTest {
    record Nivel(int nivel) {}

    private MockRestServiceServer servidor;
    private ClienteInterno cliente;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        cliente = new ClienteInterno(builder, "http://evaluacion:8083", "tok");
    }

    @Test
    void getEnviaElTokenInternoYDevuelveElCuerpoComoOk() {
        servidor.expect(requestTo("http://evaluacion:8083/internal/clientes/5/nivel"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Token", "tok"))
                .andRespond(withSuccess("{\"nivel\":2}", MediaType.APPLICATION_JSON));

        Result<Nivel, ErrorInterno> r = cliente.get("/internal/clientes/{id}/nivel", Nivel.class, 5);

        assertThat(r).isEqualTo(Result.ok(new Nivel(2)));
        servidor.verify();
    }

    @Test
    void postEnviaElCuerpoComoJson() {
        servidor.expect(requestTo("http://evaluacion:8083/internal/evaluaciones"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"nivel\":1}"))
                .andRespond(withSuccess("{\"nivel\":3}", MediaType.APPLICATION_JSON));

        var r = cliente.post("/internal/evaluaciones", new Nivel(1), Nivel.class);

        assertThat(r).isEqualTo(Result.ok(new Nivel(3)));
    }

    @Test
    void un4xxEsRechazadoConElCuerpoComoDetalle() {
        servidor.expect(requestTo("http://evaluacion:8083/internal/clientes/9/nivel"))
                .andRespond(withStatus(HttpStatus.CONFLICT).body("saldo insuficiente"));

        var r = cliente.get("/internal/clientes/{id}/nivel", Nivel.class, 9);

        assertThat(r).isEqualTo(Result.err(new ErrorInterno(ErrorInterno.Tipo.RECHAZADO, 409, "saldo insuficiente")));
    }

    @Test
    void un5xxEsNoDisponible() {
        servidor.expect(requestTo("http://evaluacion:8083/internal/clientes/9/nivel"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        var r = cliente.get("/internal/clientes/{id}/nivel", Nivel.class, 9);

        assertThat(r).isInstanceOfSatisfying(Result.Err.class, e -> {
            var error = (ErrorInterno) e.error();
            assertThat(error.tipo()).isEqualTo(ErrorInterno.Tipo.NO_DISPONIBLE);
            assertThat(error.estado()).isEqualTo(503);
            assertThat(error.codigo()).isEqualTo("INTERNO_NO_DISPONIBLE");
        });
    }

    @Test
    void unaFallaDeConexionNoLanzaYDevuelveNoDisponible() {
        servidor.expect(requestTo("http://evaluacion:8083/internal/x"))
                .andRespond(request -> { throw new java.io.IOException("sin conexión"); });

        var r = cliente.get("/internal/x", Nivel.class);

        assertThat(r).isInstanceOfSatisfying(Result.Err.class,
                e -> assertThat(((ErrorInterno) e.error()).tipo()).isEqualTo(ErrorInterno.Tipo.NO_DISPONIBLE));
    }

    @Test
    void elMensajeDelRechazoNoExponeElCuerpo() {
        var rechazo = new ErrorInterno(ErrorInterno.Tipo.RECHAZADO, 422, "detalle interno");
        assertThat(rechazo.mensaje()).doesNotContain("detalle interno").contains("422");
        assertThat(rechazo.codigo()).isEqualTo("INTERNO_RECHAZADO");
    }

    @Test
    void elConstructorSimpleUsaUnaEsperaDe3Segundos() {
        assertThat(ClienteInterno.ESPERA_POR_DEFECTO).isEqualTo(Duration.ofSeconds(3));
        assertThat(new ClienteInterno("http://x", "t")).isNotNull();
    }
}
