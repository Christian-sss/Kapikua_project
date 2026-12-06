package com.projects.kapikua_api.shared.seguridad;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalTokenFilterTest {
    private final InternalTokenFilter filtro = new InternalTokenFilter("token-interno-123");

    private int ejecutar(String ruta, String cabecera) throws Exception {
        var request = new MockHttpServletRequest("POST", ruta);
        request.setServletPath(ruta);
        if (cabecera != null) request.addHeader(InternalTokenFilter.CABECERA, cabecera);
        var response = new MockHttpServletResponse();
        var cadena = new MockFilterChain();
        filtro.doFilter(request, response, cadena);
        return cadena.getRequest() == null ? response.getStatus() : 200;
    }

    @Test
    void dejaPasarInternalConElTokenCorrecto() throws Exception {
        assertThat(ejecutar("/internal/desembolsos", "token-interno-123")).isEqualTo(200);
    }

    @Test
    void rechazaInternalSinTokenOConTokenIncorrecto() throws Exception {
        assertThat(ejecutar("/internal/desembolsos", null)).isEqualTo(401);
        assertThat(ejecutar("/internal/desembolsos", "otro")).isEqualTo(401);
        assertThat(ejecutar("/internal/parametros/vigentes", "")).isEqualTo(401);
    }

    @Test
    void noTocaLasRutasPublicas() throws Exception {
        assertThat(ejecutar("/billetera", null)).isEqualTo(200);
        assertThat(ejecutar("/internalizar", null)).isEqualTo(200);
    }

    @Test
    void exigeUnTokenConfigurado() {
        assertThatThrownBy(() -> new InternalTokenFilter(" ")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new InternalTokenFilter(null)).isInstanceOf(IllegalStateException.class);
    }
}
