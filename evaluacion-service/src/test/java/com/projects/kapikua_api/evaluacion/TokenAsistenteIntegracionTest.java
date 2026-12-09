package com.projects.kapikua_api.evaluacion;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.context.annotation.Import;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-22: el token de asistente-service es de solo lectura. En evaluacion-service solo pasa con GET a el nivel del cliente;
 * cualquier otra ruta interna, o un POST, responde 403. Entra por HTTP con el contexto completo, filtros incluidos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(DoblesDePruebaConfig.class)
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class TokenAsistenteIntegracionTest {
    private static final String CABECERA = "X-Internal-Token";

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired MockMvc mvc;
    @Value("${kapikua.interno.token}") String tokenInterno;
    @Value("${kapikua.interno.token-asistente}") String tokenAsistente;

    /** MockMvc deja vacío el servletPath, y el filtro del token lo necesita: cada petición lo fija. */
    private MockHttpServletRequestBuilder asistente(MockHttpServletRequestBuilder peticion, String ruta) {
        return peticion.servletPath(ruta).header(CABECERA, tokenAsistente);
    }

    private MockHttpServletRequestBuilder interno(MockHttpServletRequestBuilder peticion, String ruta) {
        return peticion.servletPath(ruta).header(CABECERA, tokenInterno);
    }

    private MockHttpServletRequestBuilder postJson(String ruta) {
        return post(ruta).contentType(MediaType.APPLICATION_JSON).content("{}");
    }

    @Test
    void elAsistenteLeeElNivelDelCliente() throws Exception {
        var ruta = "/internal/clientes/987654321/nivel";
        mvc.perform(asistente(get(ruta), ruta)).andExpect(status().is(org.hamcrest.Matchers.not(
                org.hamcrest.Matchers.oneOf(401, 403))));
    }

    @Test
    void elAsistenteNoEvaluaNiLeeEvaluaciones() throws Exception {
        mvc.perform(asistente(postJson("/internal/evaluaciones"), "/internal/evaluaciones")).andExpect(status().isForbidden());
        mvc.perform(asistente(postJson("/internal/evaluaciones/aval"), "/internal/evaluaciones/aval"))
                .andExpect(status().isForbidden());
        mvc.perform(asistente(get("/internal/evaluaciones/1"), "/internal/evaluaciones/1")).andExpect(status().isForbidden());
        mvc.perform(asistente(get("/internal/clientes/niveles"), "/internal/clientes/niveles").param("ids", "1"))
                .andExpect(status().isForbidden());
    }
}
