package com.projects.kapikua_api.administracion;

import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Los reportes piden el nivel de los clientes a evaluacion-service en una sola llamada. */
class NivelesClientesRestTest {
    private MockRestServiceServer servidor;
    private NivelesClientesRest niveles;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        niveles = new NivelesClientesRest(new ClienteInterno(builder, "http://evaluacion", "secreto"));
    }

    @Test
    void leeElNivelDeCadaClienteConHistorial() {
        servidor.expect(requestTo("http://evaluacion/internal/clientes/niveles?ids=5%2C7"))
                .andRespond(withSuccess("{\"5\":2,\"7\":1}", MediaType.APPLICATION_JSON));
        assertThat(niveles.de(List.of(5L, 7L))).isEqualTo(Map.of(5L, 2, 7L, 1));
        servidor.verify();
    }

    @Test
    void sinClientesNoLlama() {
        assertThat(niveles.de(List.of())).isEmpty();
        servidor.verify();
    }

    @Test
    void sinRespuestaNoHayReporte() {
        servidor.expect(requestTo("http://evaluacion/internal/clientes/niveles?ids=5")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> niveles.de(List.of(5L))).isInstanceOf(IllegalStateException.class);
    }
}
