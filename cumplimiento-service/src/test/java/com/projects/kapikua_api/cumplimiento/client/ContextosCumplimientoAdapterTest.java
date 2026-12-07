package com.projects.kapikua_api.cumplimiento.client;

import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Las llamadas de cumplimiento a billetera-service: ruta, token interno y qué hace con 404, 409 y 5xx. */
class ContextosCumplimientoAdapterTest {
    private MockRestServiceServer servidor;
    private ContextosCumplimientoAdapter adaptador;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        adaptador = new ContextosCumplimientoAdapter(new ClienteInterno(builder, "http://billetera", "secreto"),
                new ClienteIdentidad(new ClienteInterno(builder, "http://identidad", "secreto")));
    }

    @Test
    void elTitularSeLeeConElTokenInterno() {
        servidor.expect(requestTo("http://billetera/internal/billeteras/7/titular"))
                .andExpect(header(ClienteInterno.CABECERA_TOKEN, "secreto"))
                .andRespond(withSuccess("{\"usuarioId\":42}", MediaType.APPLICATION_JSON));

        assertThat(adaptador.titular(7L)).contains(new UsuarioId(42L));
        servidor.verify();
    }

    @Test
    void unaBilleteraInexistenteEsVacioPeroUnaFallaDelServidorSube() {
        servidor.expect(requestTo("http://billetera/internal/billeteras/7/titular")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(adaptador.titular(7L)).isEmpty();

        servidor.reset();
        servidor.expect(requestTo("http://billetera/internal/billeteras/8/estado"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        assertThatThrownBy(() -> adaptador.billeteraBloqueada(8L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void elClienteSeArmaConNombreYDniEnmascarado() {
        servidor.expect(requestTo("http://identidad/internal/usuarios/5"))
                .andRespond(withSuccess("{\"usuarioId\":{\"valor\":5},\"dni\":\"12345678\",\"nombres\":\"Ana\",\"apellidos\":\"Quispe\",\"correo\":\"a@b.pe\",\"dniEnmascarado\":\"****5678\",\"identidadValidada\":true,\"activo\":true}",
                        MediaType.APPLICATION_JSON));

        var datos = adaptador.cliente(new UsuarioId(5L)).orElseThrow();
        assertThat(datos.nombre()).isEqualTo("Ana Quispe");
        assertThat(datos.dniEnmascarado()).isEqualTo("****5678");
    }

    @Test
    void bloquearEnviaElMotivoYDevuelveElRechazoSiLaBilleteraNoPuede() {
        servidor.expect(requestTo("http://billetera/internal/billeteras/7/bloquear")).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.motivo").value("Escalada"))
                .andRespond(withSuccess());
        assertThat(adaptador.bloquear(7L, "Escalada")).isEmpty();

        servidor.reset();
        servidor.expect(requestTo("http://billetera/internal/billeteras/9/bloquear"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.TEXT_PLAIN).body("No se puede"));
        assertThat(adaptador.bloquear(9L, "Escalada")).contains("No se puede");
    }

    @Test
    void laOperacionDeOtroUsuarioDa404YSeTomaComoFalso() {
        servidor.expect(requestTo("http://billetera/internal/usuarios/1/transacciones/10")).andRespond(withStatus(HttpStatus.NO_CONTENT));
        servidor.expect(requestTo("http://billetera/internal/usuarios/2/transacciones/10")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(adaptador.operacionDelUsuario(new UsuarioId(1L), 10L)).isTrue();
        assertThat(adaptador.operacionDelUsuario(new UsuarioId(2L), 10L)).isFalse();
    }

    @Test
    void lasOperacionesSePidenPorRangoDeFechas() {
        var desde = OffsetDateTime.parse("2026-12-05T10:00:00-05:00");
        var hasta = desde.plusHours(24);
        servidor.expect(requestTo(org.hamcrest.Matchers.startsWith("http://billetera/internal/billeteras/7/operaciones?desde=")))
                .andRespond(withSuccess("[{\"transaccionId\":3,\"tipo\":\"PAGO_NEGOCIO\",\"monto\":{\"valor\":120.50},\"fecha\":\"2026-12-05T12:00:00-05:00\"}]",
                        MediaType.APPLICATION_JSON));

        var operaciones = adaptador.operaciones(7L, desde, hasta);
        assertThat(operaciones).hasSize(1);
        assertThat(operaciones.getFirst().transaccionId()).isEqualTo(3L);
    }
}
