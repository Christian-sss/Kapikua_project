package com.projects.kapikua_api.evaluacion.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Los cobros del cliente los entrega billetera por REST interno. */
class CobrosClienteAdapterTest {
    private static final LocalDate FECHA = LocalDate.of(2026, 12, 7);

    private MockRestServiceServer servidor;
    private CobrosClienteAdapter cobros;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        cobros = new CobrosClienteAdapter(new ClienteInterno(builder, "http://billetera", "secreto"));
    }

    @Test
    void leeLosCobrosDelPeriodo() {
        servidor.expect(requestTo("http://billetera/internal/billeteras/usuarios/5/cobros?fecha=2026-12-07&semanas=12"))
                .andExpect(header(ClienteInterno.CABECERA_TOKEN, "secreto"))
                .andRespond(withSuccess("""
                        {"semanas":12,"totalCobrado":18000.00,"semanasConCobros":12,"cantidadCobros":60,
                         "pagadoresDistintos":15,"diasAntiguedad":200}""", MediaType.APPLICATION_JSON));

        var r = cobros.delPeriodo(new UsuarioId(5L), FECHA, 12).orElseThrow();

        assertThat(r.totalCobrado()).isEqualTo(Dinero.de("18000"));
        assertThat(r.semanasConCobros()).isEqualTo(12);
        assertThat(r.cantidadCobros()).isEqualTo(60);
        assertThat(r.pagadoresDistintos()).isEqualTo(15);
        assertThat(r.diasAntiguedad()).isEqualTo(200);
        servidor.verify();
    }

    @Test
    void sinBilleteraNoHayCobros() {
        servidor.expect(requestTo("http://billetera/internal/billeteras/usuarios/6/cobros?fecha=2026-12-07&semanas=12"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(cobros.delPeriodo(new UsuarioId(6L), FECHA, 12)).isEmpty();
    }

    @Test
    void siBilleteraNoRespondeNoSeEvaluaConDatosIncompletos() {
        servidor.expect(requestTo("http://billetera/internal/billeteras/usuarios/7/cobros?fecha=2026-12-07&semanas=12"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> cobros.delPeriodo(new UsuarioId(7L), FECHA, 12))
                .isInstanceOf(IllegalStateException.class);
    }
}
