package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Lo que cumplimiento pide a identidad-service: nombre y DNI enmascarado. */
class DatosClienteAdapterTest {
    private MockRestServiceServer servidor;
    private DatosClienteAdapter adaptador;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        adaptador = new DatosClienteAdapter(new ClienteIdentidad(new ClienteInterno(builder, "http://identidad", "secreto")));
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
}
