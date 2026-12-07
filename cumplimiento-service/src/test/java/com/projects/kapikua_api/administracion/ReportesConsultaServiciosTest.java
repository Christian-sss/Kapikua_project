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

/** Fase 6: cada reporte pide sus datos al servicio dueño de las tablas (billetera-service o el monolito). */
class ReportesConsultaServiciosTest {
    private static final String VACIO = "{\"filas\":[],\"truncado\":false,\"indicadores\":[],\"graficos\":[]}";

    private MockRestServiceServer billetera;
    private MockRestServiceServer monolito;
    private ReportesConsulta consulta;
    private final Periodo mes = Periodo.de(null, null, LocalDate.of(2026, 12, 6));

    @BeforeEach
    void preparar() {
        var paraBilletera = RestClient.builder();
        var paraMonolito = RestClient.builder();
        billetera = MockRestServiceServer.bindTo(paraBilletera).build();
        monolito = MockRestServiceServer.bindTo(paraMonolito).build();
        var alertas = mock(AlertaRepository.class);
        when(alertas.diferenciasConciliacion()).thenReturn(List.of());
        consulta = new ReportesConsulta(new ClienteInterno(paraBilletera, "http://billetera", "secreto"),
                new ClienteInterno(paraMonolito, "http://monolito", "secreto"), alertas,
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
        monolito.verify();
    }

    @Test
    void creditosYCobranzaVienenDelMonolito() {
        monolito.expect(requestTo(startsWith("http://monolito/internal/reportes/creditos?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));
        monolito.expect(requestTo(startsWith("http://monolito/internal/reportes/cobranza?")))
                .andRespond(withSuccess(VACIO, MediaType.APPLICATION_JSON));

        assertThat(consulta.creditos(mes, null).vacio()).isTrue();
        assertThat(consulta.cobranza(mes, null).vacio()).isTrue();
        monolito.verify();
        billetera.verify();
    }
}
