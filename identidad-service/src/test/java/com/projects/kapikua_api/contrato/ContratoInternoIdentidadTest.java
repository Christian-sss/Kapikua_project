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

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrato de la API interna de identidad-service (ruta, código HTTP y forma del JSON), tal como la usan billetera,
 * evaluación, crédito y cumplimiento. Entra por HTTP con el contexto completo, filtros incluidos, y prepara la base solo
 * por SQL: no importa ninguna clase de producción de identidad, para que siga igual cuando el servicio cambie de
 * paquetes (fase 2 del plan hexagonal).
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class ContratoInternoIdentidadTest {
    private static final String CABECERA = "X-Internal-Token";
    private static final long INEXISTENTE = 987_654_321L;

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Value("${kapikua.interno.token}") String token;

    private record Usuario(long id, String dni) {}

    private Usuario usuario(String rol, String nombres, String apellidos) {
        var r = ThreadLocalRandom.current();
        var dni = String.valueOf(r.nextInt(10_000_000, 99_999_999));
        var id = jdbc.queryForObject("""
                insert into identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento, rol,
                                               identidad_validada, fecha_validacion, activo)
                values (?, ?, 'hash-no-usado', ?, ?, ?, ?, true, now(), true) returning id""",
                Long.class, dni, "c" + dni + "@outlook.com", nombres, apellidos, LocalDate.of(1990, 1, 1), rol);
        jdbc.update("insert into identidad.consentimiento (usuario_id, tipo, version_texto) values (?, 'TERMINOS_SERVICIO', 'v1')", id);
        return new Usuario(id, dni);
    }

    /**
     * En producción el DispatcherServlet está en "/" y el filtro del token ve la ruta completa en {@code servletPath};
     * MockMvc lo deja vacío y el filtro no actuaría. Por eso cada petición lo fija.
     */
    private static MockHttpServletRequestBuilder ruta(MockHttpServletRequestBuilder peticion, String ruta) {
        return peticion.servletPath(ruta);
    }

    private MockHttpServletRequestBuilder interno(MockHttpServletRequestBuilder peticion, String ruta) {
        return ruta(peticion, ruta).header(CABECERA, token);
    }

    @Test
    void elUsuarioSeEntregaConSusOchoCamposYUn404SiNoExiste() throws Exception {
        var ana = usuario("CLIENTE", "Ana María", "Quispe Mamani");

        mvc.perform(interno(get("/internal/usuarios/" + ana.id()), "/internal/usuarios/" + ana.id()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$.usuarioId.valor").value(ana.id()))
                .andExpect(jsonPath("$.dni").value(ana.dni()))
                .andExpect(jsonPath("$.nombres").value("Ana María"))
                .andExpect(jsonPath("$.apellidos").value("Quispe Mamani"))
                .andExpect(jsonPath("$.correo").value("c" + ana.dni() + "@outlook.com"))
                .andExpect(jsonPath("$.dniEnmascarado").value("****" + ana.dni().substring(4)))
                .andExpect(jsonPath("$.identidadValidada").value(true))
                .andExpect(jsonPath("$.activo").value(true));

        mvc.perform(interno(get("/internal/usuarios/" + INEXISTENTE), "/internal/usuarios/" + INEXISTENTE))
                .andExpect(status().isNotFound());
    }

    @Test
    void losResumenesDeVariosUsuariosNuncaTraenElDniCompleto() throws Exception {
        var ana = usuario("CLIENTE", "Ana", "Quispe");
        var luis = usuario("CLIENTE", "Luis", "Huanca");

        mvc.perform(interno(get("/internal/usuarios"), "/internal/usuarios")
                        .param("ids", ana.id() + "," + luis.id() + "," + INEXISTENTE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].id").value(containsInAnyOrder((int) ana.id(), (int) luis.id())))
                .andExpect(jsonPath("$[0].length()").value(5))
                .andExpect(jsonPath("$[0].dni").doesNotExist())
                .andExpect(jsonPath("$[0].fechaCreacion").isString())
                .andExpect(jsonPath("$[?(@.id == " + ana.id() + ")].dniEnmascarado").value(hasItem("****" + ana.dni().substring(4))))
                .andExpect(jsonPath("$[?(@.id == " + ana.id() + ")].nombre").value(hasItem("Ana Quispe")))
                .andExpect(jsonPath("$[?(@.id == " + ana.id() + ")].activo").value(hasItem(true)));
    }

    @Test
    void elReporteDeClientesSoloTraeClientesDelPeriodo() throws Exception {
        var cliente = usuario("CLIENTE", "Rosa", "Condori");
        var admin = usuario("ADMINISTRADOR", "Admin", "Kapikua");
        var formato = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
        var ahora = OffsetDateTime.now();
        Function<OffsetDateTime[], MockHttpServletRequestBuilder> periodo = p ->
                interno(get("/internal/reportes/clientes"), "/internal/reportes/clientes")
                        .param("desde", formato.format(p[0])).param("hasta", formato.format(p[1]));

        mvc.perform(periodo.apply(new OffsetDateTime[]{ahora.minusHours(1), ahora.plusHours(1)}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(hasItem((int) cliente.id())))
                .andExpect(jsonPath("$[*].id").value(not(hasItem((int) admin.id()))))
                .andExpect(jsonPath("$[0].dni").doesNotExist());
        mvc.perform(periodo.apply(new OffsetDateTime[]{ahora.minusDays(10), ahora.minusDays(9)}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(not(hasItem((int) cliente.id()))));
    }

    @Test
    void losConsentimientosSeConsultanYSeOtorganYLaGarantiaDelAvalLosRefleja() throws Exception {
        var aval = usuario("CLIENTE", "Pedro", "Mamani");
        var consentimientos = "/internal/consentimientos/" + aval.id();
        var garantia = "/internal/garantias-aval/" + aval.id();

        mvc.perform(interno(get(consentimientos), consentimientos))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$.vigentes").value(containsInAnyOrder("TERMINOS_SERVICIO")));
        mvc.perform(interno(get(garantia), garantia))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$.vigente").value(false));

        mvc.perform(interno(post(consentimientos), consentimientos)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tipo\":\"GARANTIA_AVAL\"}"))
                .andExpect(status().isNoContent());
        // Otorgar de nuevo el mismo tipo no lo duplica ni falla.
        mvc.perform(interno(post(consentimientos), consentimientos)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tipo\":\"GARANTIA_AVAL\"}"))
                .andExpect(status().isNoContent());

        mvc.perform(interno(get(consentimientos), consentimientos))
                .andExpect(jsonPath("$.vigentes").value(containsInAnyOrder("TERMINOS_SERVICIO", "GARANTIA_AVAL")));
        mvc.perform(interno(get(garantia), garantia)).andExpect(jsonPath("$.vigente").value(true));
    }

    @Test
    void losConsentimientosDeUnUsuarioQueNoExisteResponden404() throws Exception {
        var consentimientos = "/internal/consentimientos/" + INEXISTENTE;
        var garantia = "/internal/garantias-aval/" + INEXISTENTE;

        mvc.perform(interno(get(consentimientos), consentimientos)).andExpect(status().isNotFound());
        mvc.perform(interno(get(garantia), garantia)).andExpect(status().isNotFound());
        mvc.perform(interno(post(consentimientos), consentimientos)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tipo\":\"GARANTIA_AVAL\"}"))
                .andExpect(status().isNotFound());
    }

    private String generarOtp(long usuarioId, String proposito, String detalle) throws Exception {
        var respuesta = mvc.perform(interno(post("/internal/otp"), "/internal/otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":%d,\"proposito\":\"%s\",\"detalle\":\"%s\"}".formatted(usuarioId, proposito, detalle)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$.codigo").value(org.hamcrest.Matchers.matchesPattern("^[0-9]{6}$")))
                .andReturn().getResponse().getContentAsString();
        return respuesta.replaceAll("\\D", "");
    }

    private org.springframework.test.web.servlet.ResultActions validarOtp(long usuarioId, String proposito,
                                                                          String detalle, String codigo) throws Exception {
        return mvc.perform(interno(post("/internal/otp/validar"), "/internal/otp/validar")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"usuarioId\":%d,\"proposito\":\"%s\",\"detalle\":\"%s\",\"codigo\":\"%s\"}"
                        .formatted(usuarioId, proposito, detalle, codigo)));
    }

    private static String otroCodigo(String codigo) {
        return codigo.equals("000000") ? "111111" : "000000";
    }

    @Test
    void unOtpCorrectoResponde204UnaSolaVezYLuego422ConCo02() throws Exception {
        var usuario = ThreadLocalRandom.current().nextLong(1_000_000L, 9_000_000L);
        var codigo = generarOtp(usuario, "TRANSFERENCIA", "S/ 50.00 a 987654321");

        validarOtp(usuario, "TRANSFERENCIA", "S/ 50.00 a 987654321", codigo).andExpect(status().isNoContent());
        validarOtp(usuario, "TRANSFERENCIA", "S/ 50.00 a 987654321", codigo)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$.codigo").value("CO-02"))
                .andExpect(jsonPath("$.mensaje").value("El código venció o ya se usó. Pide uno nuevo."));
    }

    @Test
    void unOtpEquivocadoOParaOtraOperacionResponde422ConCo01() throws Exception {
        var usuario = ThreadLocalRandom.current().nextLong(1_000_000L, 9_000_000L);
        var codigo = generarOtp(usuario, "RETIRO", "S/ 100.00");

        validarOtp(usuario, "RETIRO", "S/ 100.00", otroCodigo(codigo))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("CO-01"))
                .andExpect(jsonPath("$.mensaje").value("El código no es correcto."));
        validarOtp(usuario, "RETIRO", "S/ 999.00", codigo)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.codigo").value("CO-01"));
        // Otro propósito no tiene código generado: es como si hubiera vencido.
        validarOtp(usuario, "TRANSFERENCIA", "S/ 100.00", codigo)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.codigo").value("CO-02"));
        // Dos fallos no lo anulan: el correcto todavía sirve.
        validarOtp(usuario, "RETIRO", "S/ 100.00", codigo).andExpect(status().isNoContent());
    }

    @Test
    void tresIntentosFallidosAnulanElOtp() throws Exception {
        var usuario = ThreadLocalRandom.current().nextLong(1_000_000L, 9_000_000L);
        var codigo = generarOtp(usuario, "ACEPTAR_OFERTA", "CRE-1");

        for (int i = 0; i < 3; i++) {
            validarOtp(usuario, "ACEPTAR_OFERTA", "CRE-1", otroCodigo(codigo))
                    .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.codigo").value("CO-01"));
        }
        validarOtp(usuario, "ACEPTAR_OFERTA", "CRE-1", codigo)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.codigo").value("CO-02"));
    }

    @Test
    void sinTokenInternoOConUnoEquivocadoTodasLasRutasInternasResponden401() throws Exception {
        var ana = usuario("CLIENTE", "Ana", "Quispe");
        var json = MediaType.APPLICATION_JSON;
        Map<String, MockHttpServletRequestBuilder> rutas = new java.util.LinkedHashMap<>();
        rutas.put("/internal/usuarios/" + ana.id(), get("/internal/usuarios/" + ana.id()));
        rutas.put("/internal/usuarios", get("/internal/usuarios").param("ids", String.valueOf(ana.id())));
        rutas.put("/internal/reportes/clientes", get("/internal/reportes/clientes")
                .param("desde", "2026-01-01T00:00:00-05:00").param("hasta", "2027-01-01T00:00:00-05:00"));
        rutas.put("/internal/consentimientos/" + ana.id(), get("/internal/consentimientos/" + ana.id()));
        rutas.put("/internal/garantias-aval/" + ana.id(), get("/internal/garantias-aval/" + ana.id()));
        rutas.put("POST /internal/consentimientos/" + ana.id(), post("/internal/consentimientos/" + ana.id())
                .contentType(json).content("{\"tipo\":\"GARANTIA_AVAL\"}"));
        rutas.put("/internal/otp", post("/internal/otp").contentType(json)
                .content("{\"usuarioId\":1,\"proposito\":\"RETIRO\",\"detalle\":\"d\"}"));
        rutas.put("/internal/otp/validar", post("/internal/otp/validar").contentType(json)
                .content("{\"usuarioId\":1,\"proposito\":\"RETIRO\",\"detalle\":\"d\",\"codigo\":\"123456\"}"));

        for (var tokenEnviado : List.of("", "token-equivocado")) {
            for (var entrada : rutas.entrySet()) {
                var servletPath = entrada.getKey().replace("POST ", "");
                var peticion = ruta(entrada.getValue(), servletPath);
                if (!tokenEnviado.isEmpty()) peticion.header(CABECERA, tokenEnviado);
                mvc.perform(peticion).andExpect(status().isUnauthorized());
            }
        }
        // Nada de lo rechazado llegó a otorgar el consentimiento.
        var consentimientos = "/internal/consentimientos/" + ana.id();
        mvc.perform(interno(get(consentimientos), consentimientos))
                .andExpect(jsonPath("$.vigentes").value(containsInAnyOrder("TERMINOS_SERVICIO")));
    }
}
