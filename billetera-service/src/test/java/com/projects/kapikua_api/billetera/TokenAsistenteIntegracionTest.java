package com.projects.kapikua_api.billetera;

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
import com.projects.kapikua_api.UsuariosDePrueba;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.concurrent.ThreadLocalRandom;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-22: el token de asistente-service es de solo lectura. En billetera-service solo pasa con GET a el resumen (saldo y movimientos) del cliente;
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
    @Autowired UsuariosDePrueba usuarios;
    @Autowired JdbcTemplate jdbc;

    private long cliente() {
        var r = ThreadLocalRandom.current();
        String dni, celular;
        do { dni = String.valueOf(r.nextInt(10_000_000, 99_999_999)); }
        while (jdbc.queryForObject("select count(*) from identidad.usuario where dni = ?", Integer.class, dni) > 0);
        do { celular = "9" + r.nextInt(10_000_000, 99_999_999); }
        while (jdbc.queryForObject("select count(*) from billetera.billetera where numero_celular = ?", Integer.class, celular) > 0);
        return usuarios.registrar(dni, "b" + dni + "@outlook.com", celular, "Bodega " + dni).valor();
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
    void elAsistenteLeeSaldoYMovimientosSinElCelular() throws Exception {
        var ana = cliente();
        jdbc.update("update billetera.billetera set saldo = 250 where usuario_id = ?", ana);
        var ruta = "/internal/billeteras/usuarios/" + ana + "/resumen";
        mvc.perform(asistente(get(ruta), ruta).param("dias", "500")).andExpect(status().isOk())
                .andExpect(jsonPath("$.saldo").value(250.0))
                .andExpect(jsonPath("$.saldoDisponible").value(250.0))
                .andExpect(jsonPath("$.movimientos").isArray())
                .andExpect(jsonPath("$.celular").doesNotExist())
                .andExpect(jsonPath("$.nombreNegocio").doesNotExist());

        var otra = "/internal/billeteras/usuarios/987654321/resumen";
        mvc.perform(asistente(get(otra), otra)).andExpect(status().isNotFound());
    }

    @Test
    void criterio5ConElTokenDelAsistenteNoSeMueveDinero() throws Exception {
        for (var ruta : new String[]{"/internal/desembolsos", "/internal/cargos", "/internal/apartados",
                "/internal/apartados/liberar", "/internal/reembolsos-aval", "/internal/retenciones/configurar",
                "/internal/billeteras/1/bloquear", "/internal/conciliacion/ejecutar"}) {
            mvc.perform(asistente(postJson(ruta), ruta)).andExpect(status().isForbidden());
        }
    }

    @Test
    void elAsistenteNoUsaOtrasConsultasInternas() throws Exception {
        var ana = cliente();
        var cobros = "/internal/billeteras/usuarios/" + ana + "/cobros";
        mvc.perform(asistente(get(cobros), cobros).param("fecha", "2026-12-01").param("semanas", "4"))
                .andExpect(status().isForbidden());
        var titular = "/internal/billeteras/1/titular";
        mvc.perform(asistente(get(titular), titular)).andExpect(status().isForbidden());
        var resumen = "/internal/billeteras/usuarios/" + ana + "/resumen";
        mvc.perform(interno(get(resumen), resumen)).andExpect(status().isOk());
    }
}
