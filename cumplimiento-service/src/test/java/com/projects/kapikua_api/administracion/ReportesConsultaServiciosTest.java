package com.projects.kapikua_api.administracion;

import com.projects.kapikua_api.cumplimiento.repository.AlertaRepository;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Cada reporte pide sus datos al servicio dueño de las tablas: billetera-service o credito-service (fase 7). */
class ReportesConsultaServiciosTest {
    private static final String VACIO = "{\"filas\":[],\"truncado\":false,\"indicadores\":[],\"graficos\":[]}";

    private MockRestServiceServer billetera;
    private MockRestServiceServer credito;
    private ReportesConsulta consulta;
    private final Periodo mes = Periodo.de(null, null, LocalDate.of(2026, 12, 6));

    @BeforeEach
    void preparar() {
        var paraBilletera = RestClient.builder();
        var paraCredito = RestClient.builder();
        billetera = MockRestServiceServer.bindTo(paraBilletera).build();
        credito = MockRestServiceServer.bindTo(paraCredito).build();
        var alertas = mock(AlertaRepository.class);
        when(alertas.diferenciasConciliacion()).thenReturn(List.of());
        consulta = new ReportesConsulta(new ClienteInterno(paraBilletera, "http://billetera", "secreto"),
                new ClienteInterno(paraCredito, "http://credito", "secreto"), alertas,
                Clock.system(ZoneId.of("America/Lima")));
    }

    @Test
    void clientesTransaccionesYConciliacionVienenDeBilletera() {
        billetera.expect(requestTo(startsWith("http://billetera/internal/reportes/clientes?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));
        billetera.expect(requestTo(startsWith("http://billetera/internal/reportes/transacciones?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));
        billetera.expect(requestTo(startsWith("http://billetera/internal/reportes/conciliacion?")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(consulta.clientes(mes, null).vacio()).isTrue();
        assertThat(consulta.transacciones(mes, null).vacio()).isTrue();
        assertThat(consulta.conciliacion(mes, null).vacio()).isTrue();
        billetera.verify();
        credito.verify();
    }

    @Test
    void creditosYCobranzaVienenDeCreditoService() {
        credito.expect(requestTo(startsWith("http://credito/internal/reportes/creditos?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));
        credito.expect(requestTo(startsWith("http://credito/internal/reportes/cobranza?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));

        assertThat(consulta.creditos(mes, null).vacio()).isTrue();
        assertThat(consulta.cobranza(mes, null).vacio()).isTrue();
        credito.verify();
        billetera.verify();
    }
}
