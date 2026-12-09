package com.projects.kapikua_api.contrato;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrato de la API interna de cumplimiento-service (ruta, código HTTP y forma del JSON), tal como la usan billetera,
 * evaluación y crédito. Entra por HTTP con el contexto completo y mira la base solo por SQL: no importa ninguna clase de
 * producción, para que siga igual cuando el servicio cambie de paquetes. Cumplimiento no publica eventos (solo los
 * consume), así que aquí no hay contrato de eventos publicados.
 */
@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=false")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class ContratoInternoCumplimientoTest {
    private static final String TOKEN = "X-Internal-Token";

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Value("${kapikua.interno.token}") String token;

    private static String referenciaNueva() {
        return "CONC-" + UUID.randomUUID().toString().substring(0, 12);
    }

    private static long billeteraNueva() {
        return ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_000_000_000L);
    }

    @Test
    void losParametrosVigentesSonUnObjetoCodigoValor() throws Exception {
        mvc.perform(get("/internal/parametros/vigentes").header(TOKEN, token))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$", hasKey("UIT")))
                .andExpect(jsonPath("$", hasKey("TOPE_OPERACION_UIT")))
                .andExpect(jsonPath("$.ALERTA_RETIRO_HORAS").value(24.0))
                .andExpect(jsonPath("$.ALERTA_RETIRO_PORC").value(90.0));
    }

    @Test
    void losCodigosFiltranYLaFechaElige() throws Exception {
        // Un código sin valor vigente no aparece: quien llama decide qué hacer.
        mvc.perform(get("/internal/parametros/vigentes").header(TOKEN, token)
                        .param("codigos", "ALERTA_RETIRO_HORAS", "ALERTA_RETIRO_PORC", "NO_EXISTE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$.ALERTA_RETIRO_HORAS").value(24.0))
                .andExpect(jsonPath("$.NO_EXISTE").doesNotExist());

        // Estos dos parámetros rigen desde 2026-12-01: antes no hay valor vigente.
        mvc.perform(get("/internal/parametros/vigentes").header(TOKEN, token)
                        .param("codigos", "ALERTA_RETIRO_HORAS").param("fecha", "2026-11-30"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/internal/parametros/vigentes").header(TOKEN, token)
                        .param("codigos", "ALERTA_RETIRO_HORAS").param("fecha", "2026-12-01"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ALERTA_RETIRO_HORAS").value(24.0));
    }

    @Test
    void crearUnaAlertaDeConciliacionResponde201YRepetirlaResponde200() throws Exception {
        var billetera = billeteraNueva();
        var referencia = referenciaNueva();
        var cuerpo = """
                {"billeteraId":%d,"referencia":"%s","regla":"CONCILIACION","detalle":"Diferencia de monto en la recarga",
                 "fecha":"2026-12-09T10:00:00-05:00"}""".formatted(billetera, referencia);

        mvc.perform(post("/internal/alertas").header(TOKEN, token).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.creada").value(true))
                .andExpect(jsonPath("$.length()").value(1));
        var fila = jdbc.queryForMap("select regla, estado, detalle from cumplimiento.alerta where referencia = ?", referencia);
        assertThat(fila).containsEntry("regla", "CONCILIACION").containsEntry("estado", "PENDIENTE")
                .containsEntry("detalle", "Diferencia de monto en la recarga");

        mvc.perform(post("/internal/alertas").header(TOKEN, token).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creada").value(false));
        assertThat(jdbc.queryForObject("select count(*) from cumplimiento.alerta where referencia = ?", Integer.class, referencia))
                .isEqualTo(1);
    }

    @Test
    void laReglaPuedeOmitirseYSeAsumeConciliacion() throws Exception {
        var referencia = referenciaNueva();
        mvc.perform(post("/internal/alertas").header(TOKEN, token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billeteraId\":%d,\"referencia\":\"%s\",\"detalle\":\"Sin regla\"}"
                                .formatted(billeteraNueva(), referencia)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.creada").value(true));
        assertThat(jdbc.queryForObject("select regla from cumplimiento.alerta where referencia = ?", String.class, referencia))
                .isEqualTo("CONCILIACION");
    }

    @Test
    void unaAlertaIncompletaOConOtraReglaSeRechazaCon400YSuMensaje() throws Exception {
        mvc.perform(post("/internal/alertas").header(TOKEN, token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"referencia\":\"X-1\",\"detalle\":\"d\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("billeteraId, referencia y detalle son obligatorios"));
        mvc.perform(post("/internal/alertas").header(TOKEN, token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billeteraId\":1,\"referencia\":\" \",\"detalle\":\"d\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("billeteraId, referencia y detalle son obligatorios"));
        mvc.perform(post("/internal/alertas").header(TOKEN, token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billeteraId\":1,\"referencia\":\"X-2\",\"regla\":\"FRACCIONAMIENTO\",\"detalle\":\"d\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("Solo se admiten alertas CONCILIACION; las demás reglas las evalúa cumplimiento"));
    }

    /**
     * MockMvc no rellena {@code servletPath} como lo hace un contenedor con el DispatcherServlet en "/", y el filtro del
     * token decide por ese dato; por eso aquí se fija a la ruta completa, que es lo que ve el filtro en producción.
     */
    private static MockHttpServletRequestBuilder sinToken(MockHttpServletRequestBuilder peticion, String ruta) {
        return peticion.servletPath(ruta);
    }

    @Test
    void sinTokenInternoOConUnoEquivocadoLasRutasInternasResponden401() throws Exception {
        var parametros = "/internal/parametros/vigentes";
        var alertas = "/internal/alertas";
        var cuerpo = "{\"billeteraId\":1,\"referencia\":\"X-3\",\"detalle\":\"d\"}";

        mvc.perform(sinToken(get(parametros), parametros)).andExpect(status().isUnauthorized());
        mvc.perform(sinToken(get(parametros), parametros).header(TOKEN, "otro-token")).andExpect(status().isUnauthorized());
        mvc.perform(sinToken(post(alertas), alertas).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isUnauthorized());
        mvc.perform(sinToken(post(alertas), alertas).header(TOKEN, "otro-token").contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select count(*) from cumplimiento.alerta where referencia = 'X-3'", Integer.class)).isZero();
    }
}
