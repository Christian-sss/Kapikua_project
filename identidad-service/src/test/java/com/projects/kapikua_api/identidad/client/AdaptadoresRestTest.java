package com.projects.kapikua_api.identidad.client;

import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Lo que identidad pregunta al monolito: si el celular ya tiene billetera y si un aval respalda un préstamo. */
class AdaptadoresRestTest {
    private MockRestServiceServer servidor;
    private CelularDisponibleAdapter celulares;
    private GarantiasAvalAdapter garantias;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        var cliente = new ClienteInterno(builder, "http://monolito", "secreto");
        celulares = new CelularDisponibleAdapter(cliente);
        garantias = new GarantiasAvalAdapter(cliente);
    }

    @Test
    void unCelularConBilleteraNoEstaLibre() {
        servidor.expect(requestTo("http://monolito/internal/billeteras/celulares/987654321"))
                .andExpect(header(ClienteInterno.CABECERA_TOKEN, "secreto"))
                .andRespond(withSuccess("{\"registrado\":true}", MediaType.APPLICATION_JSON));
        assertThat(celulares.estaLibre("987654321")).isFalse();

        servidor.reset();
        servidor.expect(requestTo("http://monolito/internal/billeteras/celulares/911111111"))
                .andRespond(withSuccess("{\"registrado\":false}", MediaType.APPLICATION_JSON));
        assertThat(celulares.estaLibre("911111111")).isTrue();
    }

    @Test
    void siBilleteraNoRespondeElRegistroNoSigue() {
        servidor.expect(requestTo("http://monolito/internal/billeteras/celulares/987654321"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> celulares.estaLibre("987654321")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void elAvalQueRespaldaUnPrestamoNoPuedeRevocarSuGarantia() {
        servidor.expect(requestTo("http://monolito/internal/avales/5/respalda-prestamo"))
                .andRespond(withSuccess("{\"respalda\":true}", MediaType.APPLICATION_JSON));
        assertThat(garantias.respaldaPrestamoVigente(new UsuarioId(5L))).isTrue();

        servidor.reset();
        servidor.expect(requestTo("http://monolito/internal/avales/6/respalda-prestamo"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> garantias.respaldaPrestamoVigente(new UsuarioId(6L))).isInstanceOf(IllegalStateException.class);
    }
}
