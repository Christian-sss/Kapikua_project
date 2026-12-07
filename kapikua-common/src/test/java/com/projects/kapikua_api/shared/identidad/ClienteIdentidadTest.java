package com.projects.kapikua_api.shared.identidad;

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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Las llamadas a identidad-service: rutas, token interno y qué hace el cliente con 404 y con fallas. */
class ClienteIdentidadTest {
    private static final UsuarioId ANA = new UsuarioId(5L);
    private static final String USUARIO = """
            {"usuarioId":{"valor":5},"dni":"12345678","nombres":"ana maría","apellidos":"quispe rojas","correo":"a@b.pe",
             "dniEnmascarado":"****5678","identidadValidada":true,"activo":true}""";

    private MockRestServiceServer servidor;
    private ClienteIdentidad identidad;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        identidad = new ClienteIdentidad(new ClienteInterno(builder, "http://identidad", "secreto"));
    }

    @Test
    void losDatosDelUsuarioSeLeenConElTokenInterno() {
        servidor.expect(requestTo("http://identidad/internal/usuarios/5"))
                .andExpect(header(ClienteInterno.CABECERA_TOKEN, "secreto"))
                .andRespond(withSuccess(USUARIO, MediaType.APPLICATION_JSON));

        var datos = identidad.porId(ANA).orElseThrow();
        assertThat(datos.dni()).isEqualTo("12345678");
        assertThat(datos.usuarioId()).isEqualTo(ANA);
        assertThat(datos.identidadValidada()).isTrue();
        servidor.verify();
    }

    @Test
    void elNombreSeEnmascaraConElPrimerNombreYLaInicialDelApellido() {
        servidor.expect(requestTo("http://identidad/internal/usuarios/5")).andRespond(withSuccess(USUARIO, MediaType.APPLICATION_JSON));
        assertThat(identidad.nombreEnmascarado(ANA)).isEqualTo("ana Q.");

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/usuarios/9")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(identidad.nombreEnmascarado(new UsuarioId(9L))).isEqualTo("Usuario Kapikua");
    }

    @Test
    void unUsuarioInexistenteEsVacioPeroUnaFallaDelServidorSube() {
        servidor.expect(requestTo("http://identidad/internal/usuarios/9")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(identidad.porId(new UsuarioId(9L))).isEmpty();

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/usuarios/5")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        assertThatThrownBy(() -> identidad.porId(ANA)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void elConsentimientoVigenteSaleDeLaListaDeVigentes() {
        servidor.expect(requestTo("http://identidad/internal/consentimientos/5")).andRespond(withSuccess(
                "{\"vigentes\":[\"TERMINOS_SERVICIO\",\"EVALUACION_CON_BILLETERA\"]}", MediaType.APPLICATION_JSON));
        assertThat(identidad.consentimientoVigente(ANA, TipoConsentimiento.EVALUACION_CON_BILLETERA)).isTrue();

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/consentimientos/5")).andRespond(withSuccess(
                "{\"vigentes\":[\"TERMINOS_SERVICIO\"]}", MediaType.APPLICATION_JSON));
        assertThat(identidad.consentimientoVigente(ANA, TipoConsentimiento.GARANTIA_AVAL)).isFalse();

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/consentimientos/5")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(identidad.consentimientoVigente(ANA, TipoConsentimiento.TERMINOS_SERVICIO)).isFalse();
    }

    @Test
    void otorgarEnviaElTipoYDiceSiElUsuarioExiste() {
        servidor.expect(requestTo("http://identidad/internal/consentimientos/5")).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.tipo").value("GARANTIA_AVAL")).andRespond(withStatus(HttpStatus.NO_CONTENT));
        assertThat(identidad.otorgarConsentimiento(ANA, TipoConsentimiento.GARANTIA_AVAL)).isTrue();

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/consentimientos/9")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(identidad.otorgarConsentimiento(new UsuarioId(9L), TipoConsentimiento.GARANTIA_AVAL)).isFalse();

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/consentimientos/5")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> identidad.otorgarConsentimiento(ANA, TipoConsentimiento.GARANTIA_AVAL))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void laGarantiaDelAvalSeLeeDeSuEndpoint() {
        servidor.expect(requestTo("http://identidad/internal/garantias-aval/5"))
                .andRespond(withSuccess("{\"vigente\":true}", MediaType.APPLICATION_JSON));
        assertThat(identidad.garantiaAvalVigente(ANA)).isTrue();

        servidor.reset();
        servidor.expect(requestTo("http://identidad/internal/garantias-aval/9")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(identidad.garantiaAvalVigente(new UsuarioId(9L))).isFalse();
    }

    @Test
    void losResumenesParaReportesSePidenPorIdsYPorPeriodo() {
        servidor.expect(requestTo("http://identidad/internal/usuarios?ids=5%2C7")).andRespond(withSuccess(
                "[{\"id\":5,\"dniEnmascarado\":\"****5678\",\"nombre\":\"Ana Quispe\",\"fechaCreacion\":\"2026-12-01T10:00:00-05:00\",\"activo\":true}]",
                MediaType.APPLICATION_JSON));
        var resumenes = identidad.resumenes(List.of(5L, 7L, 5L));
        assertThat(resumenes).hasSize(1);
        assertThat(resumenes.getFirst().dniEnmascarado()).isEqualTo("****5678");
        assertThat(identidad.resumenes(List.of())).isEmpty();

        servidor.reset();
        servidor.expect(requestTo(org.hamcrest.Matchers.startsWith("http://identidad/internal/reportes/clientes?desde=")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        var desde = OffsetDateTime.parse("2026-12-01T00:00:00-05:00");
        assertThat(identidad.clientesRegistrados(desde, desde.plusMonths(1))).isEmpty();
        servidor.verify();
    }
}
