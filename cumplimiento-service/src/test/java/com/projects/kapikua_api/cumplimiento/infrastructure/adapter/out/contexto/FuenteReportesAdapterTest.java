package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.cumplimiento.application.port.in.Periodo;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Cada reporte pide sus datos al servicio dueño de las tablas: billetera-service o credito-service (fase 7). */
class FuenteReportesAdapterTest {
    private static final String VACIO = "{\"filas\":[],\"truncado\":false,\"indicadores\":[],\"graficos\":[]}";

    private MockRestServiceServer billetera;
    private MockRestServiceServer credito;
    private FuenteReportesAdapter fuente;
    private final Periodo mes = Periodo.de(null, null, LocalDate.of(2026, 12, 6));

    @BeforeEach
    void preparar() {
        var paraBilletera = RestClient.builder();
        var paraCredito = RestClient.builder();
        billetera = MockRestServiceServer.bindTo(paraBilletera).build();
        credito = MockRestServiceServer.bindTo(paraCredito).build();
        fuente = new FuenteReportesAdapter(new ClienteInterno(paraBilletera, "http://billetera", "secreto"),
                new ClienteInterno(paraCredito, "http://credito", "secreto"));
    }

    @Test
    void clientesTransaccionesYConciliacionVienenDeBilletera() {
        billetera.expect(requestTo(startsWith("http://billetera/internal/reportes/clientes?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));
        billetera.expect(requestTo(startsWith("http://billetera/internal/reportes/transacciones?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));
        billetera.expect(requestTo(startsWith("http://billetera/internal/reportes/conciliacion?")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(fuente.clientes(mes, null, 300).vacio()).isTrue();
        assertThat(fuente.transacciones(mes, null, 300).vacio()).isTrue();
        assertThat(fuente.operacionesExternas(mes)).isEmpty();
        billetera.verify();
        credito.verify();
    }

    @Test
    void creditosYCobranzaVienenDeCreditoService() {
        credito.expect(requestTo(startsWith("http://credito/internal/reportes/creditos?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));
        credito.expect(requestTo(startsWith("http://credito/internal/reportes/cobranza?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));

        assertThat(fuente.creditos(mes, null, 300).vacio()).isTrue();
        assertThat(fuente.cobranza(mes, null, 300).vacio()).isTrue();
        credito.verify();
        billetera.verify();
    }

    @Test
    void elEstadoYElLimiteViajanEnLaConsulta() {
        credito.expect(requestTo(org.hamcrest.Matchers.allOf(startsWith("http://credito/internal/reportes/creditos?"),
                        org.hamcrest.Matchers.containsString("limite=10000"), org.hamcrest.Matchers.containsString("estado=EN_MORA"))))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));

        assertThat(fuente.creditos(mes, "EN_MORA", 10_000).vacio()).isTrue();
        credito.verify();
    }

    @Test
    void siElServicioFallaLaPaginaRecibeUn503ConElMotivo() {
        credito.expect(requestTo(startsWith("http://credito/internal/reportes/cobranza?"))).andRespond(withServerError());

        assertThatThrownBy(() -> fuente.cobranza(mes, null, 300))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getReason()).startsWith("No se pudieron consultar los datos del reporte: ");
                });
    }
}
