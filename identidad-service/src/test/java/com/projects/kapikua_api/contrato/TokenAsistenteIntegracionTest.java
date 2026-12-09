package com.projects.kapikua_api.contrato;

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
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-22: el token de asistente-service es de solo lectura. En identidad-service solo pasa con GET a los consentimientos vigentes del cliente;
 * cualquier otra ruta interna, o un POST, responde 403. Entra por HTTP con el contexto completo, filtros incluidos.
 */
@SpringBootTest
@AutoConfigureMockMvc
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
    @Autowired JdbcTemplate jdbc;

    private long cliente() {
        var dni = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999));
        while (jdbc.queryForObject("select count(*) from identidad.usuario where dni = ?", Integer.class, dni) > 0) {
            dni = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999));
        }
        var id = jdbc.queryForObject("""
                insert into identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento, rol,
                                               identidad_validada, fecha_validacion, activo)
                values (?, ?, 'hash-no-usado', 'Ana', 'Quispe', ?, 'CLIENTE', true, now(), true) returning id""",
                Long.class, dni, "a" + dni + "@outlook.com", LocalDate.of(1990, 1, 1));
        jdbc.update("insert into identidad.consentimiento (usuario_id, tipo, version_texto) values (?, 'TERMINOS_SERVICIO', 'v1')", id);
        return id;
    }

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
    void elAsistenteLeeLosConsentimientosYVeElSuyoCuandoSeOtorga() throws Exception {
        var ana = cliente();
        var ruta = "/internal/consentimientos/" + ana;
        mvc.perform(asistente(get(ruta), ruta)).andExpect(status().isOk())
                .andExpect(jsonPath("$.vigentes", not(hasItem("ASISTENTE_IA"))));

        mvc.perform(interno(post(ruta), ruta).contentType(MediaType.APPLICATION_JSON).content("{\"tipo\":\"ASISTENTE_IA\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(asistente(get(ruta), ruta)).andExpect(status().isOk())
                .andExpect(jsonPath("$.vigentes", hasItem("ASISTENTE_IA")));
    }

    @Test
    void criterio5ElAsistenteNoGeneraCodigosNiOtorgaConsentimientos() throws Exception {
        var ana = cliente();
        mvc.perform(asistente(postJson("/internal/otp"), "/internal/otp")).andExpect(status().isForbidden());
        mvc.perform(asistente(postJson("/internal/otp/validar"), "/internal/otp/validar")).andExpect(status().isForbidden());
        var ruta = "/internal/consentimientos/" + ana;
        mvc.perform(asistente(post(ruta).contentType(MediaType.APPLICATION_JSON).content("{\"tipo\":\"ASISTENTE_IA\"}"), ruta))
                .andExpect(status().isForbidden());
    }

    @Test
    void elAsistenteNoLeeLosDatosPersonalesDelUsuario() throws Exception {
        var ruta = "/internal/usuarios/" + cliente();
        mvc.perform(asistente(get(ruta), ruta)).andExpect(status().isForbidden());
        mvc.perform(interno(get(ruta), ruta)).andExpect(status().isOk());
    }
}
