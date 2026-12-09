package com.projects.kapikua_api.shared.seguridad;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalTokenFilterTest {
    private final InternalTokenFilter filtro = new InternalTokenFilter("token-interno-123");

    private int ejecutar(String ruta, String cabecera) throws Exception {
        return ejecutar(filtro, "POST", ruta, cabecera);
    }

    private static int ejecutar(InternalTokenFilter filtro, String metodo, String ruta, String cabecera) throws Exception {
        var request = new MockHttpServletRequest(metodo, ruta);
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

    // ---------------------------------------------------------------- Token del asistente (ADR-22)

    private final InternalTokenFilter conAsistente = new InternalTokenFilter("token-interno-123", "token-asistente-456",
            List.of("/internal/clientes/{id}/nivel", "/internal/billeteras/usuarios/{usuarioId}/resumen"));

    @Test
    void elAsistenteSoloConsultaConGetLasRutasDeSuListaBlanca() throws Exception {
        assertThat(ejecutar(conAsistente, "GET", "/internal/clientes/7/nivel", "token-asistente-456")).isEqualTo(200);
        assertThat(ejecutar(conAsistente, "GET", "/internal/billeteras/usuarios/7/resumen", "token-asistente-456"))
                .isEqualTo(200);
    }

    @Test
    void criterio5ConElTokenDelAsistenteLasOperacionesQueMuevenDineroDan403() throws Exception {
        for (var ruta : List.of("/internal/desembolsos", "/internal/cargos", "/internal/apartados", "/internal/otp")) {
            assertThat(ejecutar(conAsistente, "POST", ruta, "token-asistente-456")).as(ruta).isEqualTo(403);
        }
    }

    @Test
    void elAsistenteNoUsaOtrosMetodosNiOtrasRutas() throws Exception {
        assertThat(ejecutar(conAsistente, "POST", "/internal/clientes/7/nivel", "token-asistente-456")).isEqualTo(403);
        assertThat(ejecutar(conAsistente, "PUT", "/internal/clientes/7/nivel", "token-asistente-456")).isEqualTo(403);
        assertThat(ejecutar(conAsistente, "DELETE", "/internal/clientes/7/nivel", "token-asistente-456")).isEqualTo(403);
        assertThat(ejecutar(conAsistente, "GET", "/internal/clientes/niveles", "token-asistente-456")).isEqualTo(403);
        assertThat(ejecutar(conAsistente, "GET", "/internal/clientes/7/nivel/extra", "token-asistente-456")).isEqualTo(403);
        assertThat(ejecutar(conAsistente, "GET", "/internal/clientes/7/nivel/", "token-asistente-456")).isEqualTo(403);
    }

    @Test
    void elTokenInternoSigueValiendoParaTodoYUnTokenDesconocidoDa401() throws Exception {
        assertThat(ejecutar(conAsistente, "POST", "/internal/desembolsos", "token-interno-123")).isEqualTo(200);
        assertThat(ejecutar(conAsistente, "GET", "/internal/clientes/7/nivel", "otro")).isEqualTo(401);
    }

    @Test
    void sinTokenDelAsistenteConfiguradoElServicioNoLoAcepta() throws Exception {
        var sinAsistente = new InternalTokenFilter("token-interno-123", " ", List.of("/internal/clientes/{id}/nivel"));
        assertThat(ejecutar(sinAsistente, "GET", "/internal/clientes/7/nivel", "token-asistente-456")).isEqualTo(401);
        assertThat(ejecutar(filtro, "GET", "/internal/clientes/7/nivel", "token-asistente-456")).isEqualTo(401);
    }

    @Test
    void elTokenDelAsistenteDebeSerDistintoYSusRutasInternas() {
        assertThatThrownBy(() -> new InternalTokenFilter("mismo", "mismo", List.of()))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new InternalTokenFilter("a", "b", List.of("/billetera")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
