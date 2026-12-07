package com.projects.kapikua_api.credito.client;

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
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Lo que créditos le pide a billetera-service por REST interno y cómo traduce sus respuestas (fase 6). */
class BilleteraClienteTest {
    static final UsuarioId ANA = new UsuarioId(5L);

    private MockRestServiceServer servidor;
    private BilleteraCliente cliente;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        cliente = new BilleteraCliente(new ClienteInterno(builder, "http://billetera", "secreto"), JsonMapper.builder().build());
    }

    private static <T> T ok(Result<T, ErrorCredito> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<T, ErrorCredito>) r).valor();
    }

    private static ErrorCredito err(Result<?, ErrorCredito> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<?, ErrorCredito>) r).error();
    }

    private static String rechazo(String codigo, String mensaje) {
        return "{\"codigo\":\"" + codigo + "\",\"mensaje\":\"" + mensaje + "\"}";
    }

    @Test
    void elDesembolsoViajaConSuReferenciaYElTokenInterno() {
        servidor.expect(requestTo("http://billetera/internal/desembolsos"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(ClienteInterno.CABECERA_TOKEN, "secreto"))
                .andExpect(jsonPath("$.usuarioId").value(5))
                .andExpect(jsonPath("$.monto").value(800))
                .andExpect(jsonPath("$.referencia").value("DES-EFA-1"))
                .andRespond(withSuccess("{\"transaccionId\":77}", MediaType.APPLICATION_JSON));

        assertThat(ok(cliente.acreditarDesembolso(ANA, Dinero.de("800"), "DES-EFA-1", "Desembolso"))).isEqualTo(77L);
        servidor.verify();
    }

    @Test
    void unRechazoDelDesembolsoMuestraElMensajeDeBilletera() {
        servidor.expect(requestTo("http://billetera/internal/desembolsos"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT).contentType(MediaType.APPLICATION_JSON)
                        .body(rechazo("BI-09", "Tu saldo superaría el máximo permitido.")));

        assertThat(err(cliente.acreditarDesembolso(ANA, Dinero.de("800"), "DES-EFA-1", "Desembolso")))
                .isEqualTo(new ErrorCredito.DesembolsoNoPermitido("Tu saldo superaría el máximo permitido."));
    }

    @Test
    void sinRespuestaDeBilleteraElDesembolsoQuedaParaReintentar() {
        servidor.expect(requestTo("http://billetera/internal/desembolsos"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(err(cliente.acreditarDesembolso(ANA, Dinero.de("800"), "DES-EFA-1", "Desembolso")))
                .isEqualTo(new ErrorCredito.BilleteraNoDisponible());
    }

    @Test
    void sinRespuestaDeBilleteraLaVerificacionDelIngresoNoEsUnRechazo() {
        servidor.expect(requestTo("http://billetera/internal/billeteras/5/verificar-ingreso?monto=800.00"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(err(cliente.verificarIngreso(ANA, Dinero.de("800")))).isEqualTo(new ErrorCredito.BilleteraNoDisponible());
    }

    @Test
    void elCargoRepetidoLlegaComoNoNuevo() {
        servidor.expect(twice(), requestTo("http://billetera/internal/cargos"))
                .andExpect(jsonPath("$.referencia").value("CUO-1-2026-12-06"))
                .andExpect(jsonPath("$.usarApartado").value(10))
                .andRespond(withSuccess("{\"transaccionId\":9,\"cobrado\":30,\"deApartado\":10,\"nuevo\":false}",
                        MediaType.APPLICATION_JSON));

        for (int i = 0; i < 2; i++) {
            var cargo = ok(cliente.cobrar(ANA, Dinero.de("30"), Dinero.de("10"), false, false, "CUO-1-2026-12-06", "Cuota 1"));
            assertThat(cargo).isEqualTo(new OperacionesBilletera.Cargo(9L, Dinero.de("30"), Dinero.de("10"), false));
        }
        servidor.verify();
    }

    @Test
    void saldoInsuficienteEnUnCargoSeDistingue() {
        servidor.expect(requestTo("http://billetera/internal/cargos"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT).contentType(MediaType.APPLICATION_JSON)
                        .body(rechazo("BI-07", "No tienes saldo disponible suficiente.")));
        servidor.expect(requestTo("http://billetera/internal/reembolsos-aval"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT).contentType(MediaType.APPLICATION_JSON)
                        .body(rechazo("BI-02", "La billetera está bloqueada.")));

        assertThat(err(cliente.cobrar(ANA, Dinero.de("30"), Dinero.CERO, true, false, "R1", "x")))
                .isEqualTo(new ErrorCredito.SaldoInsuficienteParaPagar(Dinero.de("30").toString()));
        assertThat(err(cliente.reembolsarAval(ANA, new UsuarioId(6L), Dinero.de("20"), "R2", "x")))
                .isEqualTo(new ErrorCredito.OperacionBilleteraNoPermitida("La billetera está bloqueada."));
    }

    @Test
    void sinRespuestaElMensajeEsElDeServicioNoDisponible() {
        servidor.expect(requestTo("http://billetera/internal/apartados/liberar"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        var error = err(cliente.liberarApartado(ANA, Dinero.de("5"), "LIB-1"));
        assertThat(error).isInstanceOf(ErrorCredito.OperacionBilleteraNoPermitida.class);
        assertThat(error.mensaje()).contains("no está disponible");
    }

    @Test
    void apartarDevuelveLoApartadoOCeroSiBilleteraNoPudo() {
        servidor.expect(requestTo("http://billetera/internal/apartados"))
                .andExpect(jsonPath("$.referencia").value("RET-APA-31"))
                .andRespond(withSuccess("{\"monto\":12.50}", MediaType.APPLICATION_JSON));
        servidor.expect(requestTo("http://billetera/internal/apartados"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT));

        assertThat(cliente.apartar(ANA, Dinero.de("25"), "RET-APA-31")).isEqualTo(Dinero.de("12.50"));
        assertThat(cliente.apartar(ANA, Dinero.de("25"), "RET-APA-32")).isEqualTo(Dinero.CERO);
    }

    @Test
    void liberarCeroNoLlamaABilletera() {
        assertThat(cliente.liberarApartado(ANA, Dinero.CERO, "LIB-0").esOk()).isTrue();
        servidor.verify();
    }

    @Test
    void laRetencionSeConfiguraYSeDesactivaPorPrestamo() {
        servidor.expect(requestTo("http://billetera/internal/retenciones/configurar"))
                .andExpect(jsonPath("$.porcentaje").value(10))
                .andExpect(jsonPath("$.prestamoId").value(9))
                .andRespond(withNoContent());
        servidor.expect(requestTo("http://billetera/internal/retenciones/desactivar"))
                .andExpect(jsonPath("$.usuarioId").value(5))
                .andExpect(jsonPath("$.prestamoId").value(9))
                .andRespond(withNoContent());

        assertThat(cliente.configurarRetencion(ANA, 10, 9L).esOk()).isTrue();
        assertThat(cliente.desactivarRetencion(ANA, 9L).esOk()).isTrue();
        servidor.verify();
    }

    @Test
    void laVerificacionDelIngresoYElAvalPorCelular() {
        servidor.expect(requestTo("http://billetera/internal/billeteras/5/verificar-ingreso?monto=800.00"))
                .andRespond(withNoContent());
        servidor.expect(requestTo("http://billetera/internal/billeteras/celulares/987654321/usuario"))
                .andRespond(withSuccess("{\"usuarioId\":6}", MediaType.APPLICATION_JSON));
        servidor.expect(requestTo("http://billetera/internal/billeteras/celulares/911111111/usuario"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        servidor.expect(requestTo("http://billetera/internal/billeteras/celulares/922222222/usuario"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(cliente.verificarIngreso(ANA, Dinero.de("800")).esOk()).isTrue();
        assertThat(cliente.usuarioPorCelular("987654321")).contains(new UsuarioId(6L));
        assertThat(cliente.usuarioPorCelular("911111111")).isEmpty();
        assertThatThrownBy(() -> cliente.usuarioPorCelular("922222222")).isInstanceOf(IllegalStateException.class);
    }
}
