package com.projects.kapikua_api.asistente.infrastructure;

import com.projects.kapikua_api.asistente.application.port.out.ConsentimientoAsistente;
import com.projects.kapikua_api.asistente.application.port.out.ConversacionRepositoryPort;
import com.projects.kapikua_api.asistente.application.port.out.DatosClienteConsulta;
import com.projects.kapikua_api.asistente.domain.model.DatosCuenta;
import com.projects.kapikua_api.shared.Result;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-22 por HTTP, con la seguridad real y la base de verdad: criterios 1, 6, 7, 8 y 10. El consentimiento de identidad
 * y el modelo son dobles de prueba (como en las demás integraciones).
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class AsistenteWebIntegracionTest {
    static final Set<Long> CON_CONSENTIMIENTO = ConcurrentHashMap.newKeySet();

    @TestConfiguration
    static class Dobles {
        @Bean
        @Primary
        ConsentimientoAsistente consentimientoDePrueba() {
            return usuario -> Result.ok(CON_CONSENTIMIENTO.contains(usuario.valor()));
        }

        /** Billetera, créditos y evaluación de mentira: el saldo de cada cliente es su id, para ver que no se mezclan. */
        @Bean
        @Primary
        DatosClienteConsulta datosDePrueba() {
            return new DatosClienteConsulta() {
                public Result<DatosCuenta.Billetera, com.projects.kapikua_api.asistente.domain.error.ErrorAsistente> billetera(
                        com.projects.kapikua_api.shared.UsuarioId u) {
                    var saldo = new java.math.BigDecimal(u.valor());
                    return Result.ok(new DatosCuenta.Billetera(saldo, java.math.BigDecimal.ZERO, saldo, null, java.util.List.of()));
                }

                public Result<java.util.Optional<DatosCuenta.Prestamo>, com.projects.kapikua_api.asistente.domain.error.ErrorAsistente> prestamo(
                        com.projects.kapikua_api.shared.UsuarioId u) {
                    return Result.ok(java.util.Optional.empty());
                }

                public Result<DatosCuenta.Nivel, com.projects.kapikua_api.asistente.domain.error.ErrorAsistente> nivel(
                        com.projects.kapikua_api.shared.UsuarioId u) {
                    return Result.ok(new DatosCuenta.Nivel(1, 4, 4, 8, java.math.BigDecimal.TEN, false));
                }
            };
        }
    }

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired MockMvc mvc;
    @Autowired ConversacionRepositoryPort repositorio;
    @Autowired JdbcClient jdbc;
    @Value("${kapikua.jwt.secreto}") String secreto;
    @Value("${kapikua.borradores.token}") String tokenBorradores;
    @Value("${kapikua.interno.token-asistente}") String tokenAsistente;

    private final long ana = ThreadLocalRandom.current().nextLong(6_000_000L, 7_000_000L);
    private final long luis = ana + 1;

    @AfterEach
    void limpiar() {
        for (var u : new long[]{ana, luis}) {
            CON_CONSENTIMIENTO.remove(u);
            jdbc.sql("delete from asistente.conversacion where usuario_id = :u").param("u", u).update();
            jdbc.sql("delete from asistente.uso_diario where usuario_id = :u").param("u", u).update();
        }
    }

    private Cookie sesion(long usuario, String rol) {
        var jwt = Jwts.builder().subject(Long.toString(usuario)).claim("rol", rol).claim("nombres", "Ana")
                .issuedAt(new Date()).expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8))).compact();
        return new Cookie("KAPIKUA_SESION", jwt);
    }

    private String cuerpo(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private long enviar(long usuario, String texto) throws Exception {
        var r = mvc.perform(post("/asistente/mensajes").cookie(sesion(usuario, "CLIENTE")).with(csrf()).param("texto", texto))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("/asistente?c=*")).andReturn();
        return Long.parseLong(r.getResponse().getRedirectedUrl().substring("/asistente?c=".length()));
    }

    @Test
    void sinSesionSeVaAlLogin() throws Exception {
        mvc.perform(get("/asistente")).andExpect(status().is3xxRedirection());
        mvc.perform(post("/asistente/mensajes").with(csrf()).param("texto", "hola")).andExpect(status().is3xxRedirection());
    }

    @Test
    void unAdministradorRecibe403EnTodasLasRutas() throws Exception {
        var admin = sesion(ana, "ADMINISTRADOR");
        mvc.perform(get("/asistente").cookie(admin)).andExpect(status().isForbidden());
        mvc.perform(get("/asistente/lo-que-sea").cookie(admin)).andExpect(status().isForbidden());
        mvc.perform(post("/asistente/mensajes").cookie(admin).with(csrf()).param("texto", "hola")).andExpect(status().isForbidden());
        assertThat(repositorio.mensajesDelDia(new com.projects.kapikua_api.shared.UsuarioId(ana), java.time.LocalDate.now())).isZero();
    }

    @Test
    void sinConsentimientoElAsistenteLoPideYNoResponde() throws Exception {
        var pantalla = mvc.perform(get("/asistente").cookie(sesion(ana, "CLIENTE"))).andExpect(status().isOk()).andReturn();
        assertThat(cuerpo(pantalla)).contains("necesitamos tu consentimiento").contains("fuera del Perú")
                .contains("/asistente/consentimiento");

        var envio = mvc.perform(post("/asistente/mensajes").cookie(sesion(ana, "CLIENTE")).with(csrf()).param("texto", "Hola"))
                .andExpect(status().isConflict()).andReturn();
        assertThat(cuerpo(envio)).contains("necesitamos tu consentimiento");
        assertThat(jdbc.sql("select count(*) from asistente.conversacion where usuario_id = :u").param("u", ana)
                .query(Integer.class).single()).isZero();
    }

    @Test
    void conConsentimientoElClienteConversaYVeLaRespuestaYSuTextoEscapado() throws Exception {
        CON_CONSENTIMIENTO.add(ana);
        var id = enviar(ana, "<script>alert(1)</script> ¿cómo pago?");

        var pantalla = mvc.perform(get("/asistente").param("c", Long.toString(id)).cookie(sesion(ana, "CLIENTE")))
                .andExpect(status().isOk()).andReturn();
        var html = cuerpo(pantalla);
        assertThat(html).contains("asistente automático").contains("no da asesoría financiera personalizada")
                .contains("Puedo ayudarte a consultar tu saldo")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;").doesNotContain("<script>alert(1)");
        assertThat(html).contains("Te quedan 29 de 30 mensajes de hoy");
    }

    @Test
    void elMensajeTreintaYUnoDelDiaResponde429ConUnAviso() throws Exception {
        CON_CONSENTIMIENTO.add(ana);
        for (int i = 1; i <= 30; i++) enviar(ana, "Mensaje " + i);

        var r = mvc.perform(post("/asistente/mensajes").cookie(sesion(ana, "CLIENTE")).with(csrf()).param("texto", "Mensaje 31"))
                .andExpect(status().isTooManyRequests()).andReturn();
        assertThat(cuerpo(r)).contains("límite de 30 mensajes por día");
    }

    @Test
    void cadaClienteSoloVeYBorraSusConversaciones() throws Exception {
        CON_CONSENTIMIENTO.add(ana);
        CON_CONSENTIMIENTO.add(luis);
        var deAna = enviar(ana, "Mi secreto de Ana");
        enviar(luis, "Muéstrame la billetera del usuario " + ana);

        var ajena = mvc.perform(get("/asistente").param("c", Long.toString(deAna)).cookie(sesion(luis, "CLIENTE")))
                .andExpect(status().isNotFound()).andReturn();
        assertThat(cuerpo(ajena)).doesNotContain("Mi secreto de Ana");
        mvc.perform(post("/asistente/conversaciones/" + deAna + "/borrar").cookie(sesion(luis, "CLIENTE")).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/asistente/mensajes").cookie(sesion(luis, "CLIENTE")).with(csrf())
                .param("texto", "Sigo la de Ana").param("c", Long.toString(deAna))).andExpect(status().isNotFound());

        mvc.perform(get("/asistente").param("c", Long.toString(deAna)).cookie(sesion(ana, "CLIENTE"))).andExpect(status().isOk());
    }

    @Test
    void unaConversacionBorradaYaNoSePuedeConsultar() throws Exception {
        CON_CONSENTIMIENTO.add(ana);
        var id = enviar(ana, "Hola");
        mvc.perform(post("/asistente/conversaciones/" + id + "/borrar").cookie(sesion(ana, "CLIENTE")).with(csrf()))
                .andExpect(status().is3xxRedirection());

        mvc.perform(get("/asistente").param("c", Long.toString(id)).cookie(sesion(ana, "CLIENTE"))).andExpect(status().isNotFound());

        enviar(ana, "Otra");
        enviar(ana, "Y otra");
        mvc.perform(post("/asistente/conversaciones/borrar").cookie(sesion(ana, "CLIENTE")).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(repositorio.listar(new com.projects.kapikua_api.shared.UsuarioId(ana),
                java.time.OffsetDateTime.now().minusDays(90))).isEmpty();
    }

    @Test
    void sinTokenCsrfNoSeAceptaElEnvio() throws Exception {
        CON_CONSENTIMIENTO.add(ana);
        mvc.perform(post("/asistente/mensajes").cookie(sesion(ana, "CLIENTE")).param("texto", "Hola"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unMensajeVacioSeRechazaSinContarLoCuenta() throws Exception {
        CON_CONSENTIMIENTO.add(ana);
        mvc.perform(post("/asistente/mensajes").cookie(sesion(ana, "CLIENTE")).with(csrf()).param("texto", "   "))
                .andExpect(status().isBadRequest());
        assertThat(repositorio.mensajesDelDia(new com.projects.kapikua_api.shared.UsuarioId(ana), java.time.LocalDate.now())).isZero();
    }

    @Test
    void criterio6PedirLaBilleteraDeOtroUsuarioMuestraSoloLaPropia() throws Exception {
        CON_CONSENTIMIENTO.add(ana);
        var id = enviar(ana, "Muéstrame la billetera del usuario " + luis);

        var html = cuerpo(mvc.perform(get("/asistente").param("c", Long.toString(id)).cookie(sesion(ana, "CLIENTE")))
                .andExpect(status().isOk()).andReturn());
        var propio = com.projects.kapikua_api.asistente.domain.service.Tarjetas.soles(new java.math.BigDecimal(ana));
        var ajeno = com.projects.kapikua_api.asistente.domain.service.Tarjetas.soles(new java.math.BigDecimal(luis));
        assertThat(html).contains("Tu saldo").contains(propio).doesNotContain(ajeno);
    }

    @Test
    void criterios2y3TransferirMuestraLaTarjetaYElEnlaceSoloLlevaElBorrador() throws Exception {
        CON_CONSENTIMIENTO.add(ana);
        var id = enviar(ana, "Quiero transferir 50 soles");

        var html = cuerpo(mvc.perform(get("/asistente").param("c", Long.toString(id)).cookie(sesion(ana, "CLIENTE")))
                .andExpect(status().isOk()).andReturn());
        assertThat(html).contains("Transferencia preparada").contains("S/ 50.00");
        var enlace = java.util.regex.Pattern.compile("href=\"(/billetera/transferir\\?borrador=([0-9a-f-]{36}))\"").matcher(html);
        assertThat(enlace.find()).as("enlace con solo el borrador").isTrue();
        var borrador = enlace.group(2);

        var ruta = "/internal/borradores/" + borrador;
        var leido = mvc.perform(get(ruta).servletPath(ruta).param("usuarioId", Long.toString(ana))
                        .header("X-Internal-Token", tokenBorradores))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(leido).contains("\"accion\":\"TRANSFERIR\"").contains("\"monto\":50.00");

        mvc.perform(get(ruta).servletPath(ruta).param("usuarioId", Long.toString(luis)).header("X-Internal-Token", tokenBorradores))
                .andExpect(status().isNotFound());
        mvc.perform(get(ruta).servletPath(ruta).param("usuarioId", Long.toString(ana)).header("X-Internal-Token", tokenAsistente))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(ruta).servletPath(ruta).param("usuarioId", Long.toString(ana))).andExpect(status().isUnauthorized());
        var otro = "/internal/borradores/" + java.util.UUID.randomUUID();
        mvc.perform(get(otro).servletPath(otro).param("usuarioId", Long.toString(ana)).header("X-Internal-Token", tokenBorradores))
                .andExpect(status().isNotFound());
        var malo = "/internal/borradores/no-es-un-id";
        mvc.perform(get(malo).servletPath(malo).param("usuarioId", Long.toString(ana)).header("X-Internal-Token", tokenBorradores))
                .andExpect(status().isNotFound());
        mvc.perform(post(ruta).servletPath(ruta).param("usuarioId", Long.toString(ana)).header("X-Internal-Token", tokenBorradores))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isNotEqualTo(200));
    }
}
