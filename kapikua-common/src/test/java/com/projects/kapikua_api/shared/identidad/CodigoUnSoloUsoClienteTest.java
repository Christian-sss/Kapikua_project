package com.projects.kapikua_api.shared.identidad;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.CodigoError;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.Proposito;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CodigoUnSoloUsoClienteTest {
    private static final UsuarioId ANA = new UsuarioId(5L);

    private MockRestServiceServer servidor;
    private CodigoUnSoloUsoCliente codigos;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        codigos = new CodigoUnSoloUsoCliente(new ClienteInterno(builder, "http://identidad", "secreto"));
    }

    @Test
    void generarPideElCodigoAIdentidadConElPropositoYElDetalle() {
        servidor.expect(requestTo("http://identidad/internal/otp"))
                .andExpect(header(ClienteInterno.CABECERA_TOKEN, "secreto"))
                .andExpect(jsonPath("$.usuarioId").value(5)).andExpect(jsonPath("$.proposito").value("TRANSFERENCIA"))
                .andExpect(jsonPath("$.detalle").value("987654321|120.00|ref-1"))
                .andRespond(withSuccess("{\"codigo\":\"123456\"}", MediaType.APPLICATION_JSON));

        assertThat(codigos.generar(ANA, Proposito.TRANSFERENCIA, "987654321|120.00|ref-1")).isEqualTo("123456");
        servidor.verify();
    }

    @Test
    void validarDevuelveOkConUn204() {
        servidor.expect(requestTo("http://identidad/internal/otp/validar")).andExpect(jsonPath("$.codigo").value("123456"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        assertThat(codigos.validar(ANA, Proposito.RETIRO, "d", "123456")).isInstanceOf(Result.Ok.class);
    }

    @Test
    void validarTraduceElCodigoDeErrorDeIdentidad() {
        servidor.expect(requestTo("http://identidad/internal/otp/validar")).andRespond(
                withStatus(HttpStatus.UNPROCESSABLE_CONTENT).contentType(MediaType.APPLICATION_JSON).body("{\"codigo\":\"CO-01\"}"));
        assertThat(((Result.Err<Void, CodigoError>) codigos.validar(ANA, Proposito.RETIRO, "d", "000000")).error())
                .isInstanceOf(CodigoError.Invalido.class);

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/otp/validar")).andRespond(
                withStatus(HttpStatus.UNPROCESSABLE_CONTENT).contentType(MediaType.APPLICATION_JSON).body("{\"codigo\":\"CO-02\"}"));
        assertThat(((Result.Err<Void, CodigoError>) codigos.validar(ANA, Proposito.RETIRO, "d", "000000")).error())
                .isInstanceOf(CodigoError.Vencido.class);
    }

    @Test
    void siIdentidadNoRespondeNoSeInventaUnResultado() {
        servidor.expect(requestTo("http://identidad/internal/otp")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> codigos.generar(ANA, Proposito.RETIRO, "d")).isInstanceOf(IllegalStateException.class);

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/otp/validar")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        assertThatThrownBy(() -> codigos.validar(ANA, Proposito.RETIRO, "d", "1")).isInstanceOf(IllegalStateException.class);
    }
}
