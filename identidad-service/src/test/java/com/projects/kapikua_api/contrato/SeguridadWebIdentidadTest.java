package com.projects.kapikua_api.contrato;

import com.projects.kapikua_api.shared.seguridad.ValidadorJwt;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockReset;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Seguridad web de identidad con la cadena de filtros real: captcha antes que las credenciales (RNF-18), el 403 por rol
 * (RNF-05) y la sesión en la cookie {@code KAPIKUA_SESION} con el JWT que validan los demás servicios. Los tokens se
 * firman aquí con jjwt y el secreto de pruebas, sin pasar por el emisor de identidad, y la base se prepara por SQL: no
 * importa ninguna clase de producción de identidad, para que siga igual cuando el servicio pase a hexagonal.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class SeguridadWebIdentidadTest {
    private static final String COOKIE = "KAPIKUA_SESION";
    private static final String CLAVE = "Kapikua2026";
    private static final String CAPTCHA_INCORRECTO = "El número de verificación no es correcto o venció. Inténtalo de nuevo.";

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Value("${kapikua.jwt.secreto}") String secreto;
    /**
     * El BCrypt que configura identidad, espiado para saber si alguien llegó a comprobar una contraseña. Sin reinicio
     * automático: así se conserva la llamada que hace el inicio de sesión al arrancar, que sirve de control.
     */
    @MockitoSpyBean(reset = MockReset.NONE) PasswordEncoder cifrador;

    private record Usuario(long id, String correo, String dni) {}

    private Usuario usuario(String rol, boolean activo) {
        var dni = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999));
        var correo = "s" + dni + "@outlook.com";
        var id = jdbc.queryForObject("""
                insert into identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento, rol,
                                               identidad_validada, fecha_validacion, activo)
                values (?, ?, ?, 'Lucía', 'Torres', ?, ?, true, now(), ?) returning id""",
                Long.class, dni, correo, new BCryptPasswordEncoder(10).encode(CLAVE), LocalDate.of(1990, 1, 1), rol, activo);
        return new Usuario(id, correo, dni);
    }

    private String jwt(long usuarioId, String rol, Duration vida, String secretoFirma) {
        var ahora = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(usuarioId))
                .claim("rol", rol)
                .claim("nombres", "Lucía")
                .issuedAt(Date.from(ahora.minusSeconds(1)))
                .expiration(Date.from(ahora.plus(vida)))
                .signWith(Keys.hmacShaKeyFor(secretoFirma.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private Cookie sesion(Usuario u, String rol) {
        return new Cookie(COOKIE, jwt(u.id(), rol, Duration.ofMinutes(15), secreto));
    }

    private static Optional<String> cookieDeSesion(MockHttpServletResponse respuesta) {
        return respuesta.getHeaders(HttpHeaders.SET_COOKIE).stream().filter(c -> c.startsWith(COOKIE + "=")).findFirst();
    }

    // ---------- Captcha antes que las credenciales (RNF-18) ----------

    @Test
    void conElCaptchaMaloOSinCaptchaSeRechazaSinLlegarAComprobarLaContrasena() throws Exception {
        var lucia = usuario("CLIENTE", true);
        // Control: el BCrypt espiado es el que usa el inicio de sesión (al arrancar cifra su hash de relleno).
        verify(cifrador, atLeastOnce()).encode("kapikua-relleno-sin-uso");
        clearInvocations(cifrador);

        var capturaMala = mvc.perform(post("/login").with(csrf())
                        .param("usuario", lucia.correo()).param("contrasena", CLAVE)
                        .param("captchaId", "reto-que-no-existe").param("captcha", "12345"))
                .andExpect(status().isOk())
                .andExpect(view().name("identidad/login"))
                .andExpect(model().attribute("error", CAPTCHA_INCORRECTO))
                .andExpect(model().attribute("usuario", lucia.correo()))
                .andExpect(model().attributeExists("captcha"))
                .andReturn().getResponse();
        assertThat(cookieDeSesion(capturaMala)).as("no se emite sesión").isEmpty();

        var sinCaptcha = mvc.perform(post("/login").with(csrf())
                        .param("usuario", lucia.dni()).param("contrasena", CLAVE))
                .andExpect(status().isOk())
                .andExpect(view().name("identidad/login"))
                .andExpect(model().attribute("error", CAPTCHA_INCORRECTO))
                .andReturn().getResponse();
        assertThat(cookieDeSesion(sinCaptcha)).isEmpty();

        // Con un usuario que no existe el mensaje también es el del captcha: no se revela nada de las credenciales.
        mvc.perform(post("/login").with(csrf())
                        .param("usuario", "nadie@outlook.com").param("contrasena", "otra")
                        .param("captchaId", "x").param("captcha", "00000"))
                .andExpect(model().attribute("error", CAPTCHA_INCORRECTO));

        verify(cifrador, never()).matches(any(), any());
    }

    @Test
    void elFormularioDeLoginEntregaUnCaptchaNuevo() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("identidad/login"))
                .andExpect(model().attributeExists("captcha"));
    }

    // ---------- 403 por rol (RNF-05) ----------

    @Test
    void unClienteRecibe403EnLasRutasDeAdministrador() throws Exception {
        var cliente = usuario("CLIENTE", true);

        mvc.perform(get("/admin").cookie(sesion(cliente, "CLIENTE"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/reportes").cookie(sesion(cliente, "CLIENTE"))).andExpect(status().isForbidden());
    }

    @Test
    void unAdministradorEntraASuPanel() throws Exception {
        var admin = usuario("ADMINISTRADOR", true);

        mvc.perform(get("/admin").cookie(sesion(admin, "ADMINISTRADOR")))
                .andExpect(status().isOk())
                .andExpect(view().name("identidad/inicio"));
    }

    @Test
    void elRolSaleDeLaBaseYNoDelToken() throws Exception {
        var cliente = usuario("CLIENTE", true);

        // Un token bien firmado que dice ADMINISTRADOR no sirve si en la base el usuario es CLIENTE.
        mvc.perform(get("/admin").cookie(sesion(cliente, "ADMINISTRADOR"))).andExpect(status().isForbidden());
    }

    @Test
    void laEntradaComunLlevaACadaRolASuInicio() throws Exception {
        var cliente = usuario("CLIENTE", true);
        var admin = usuario("ADMINISTRADOR", true);

        mvc.perform(get("/inicio").cookie(sesion(cliente, "CLIENTE"))).andExpect(redirectedUrl("/billetera"));
        mvc.perform(get("/").cookie(sesion(admin, "ADMINISTRADOR"))).andExpect(redirectedUrl("/admin"));
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(view().name("identidad/portada"));
    }

    // ---------- Sesión: cookie y JWT ----------

    @Test
    void sinSesionLasRutasProtegidasLlevanAlLogin() throws Exception {
        mvc.perform(get("/admin")).andExpect(redirectedUrl("/login"));
    }

    @Test
    void unTokenAjenoVencidoODeUnUsuarioInactivoCierraLaSesion() throws Exception {
        var activo = usuario("ADMINISTRADOR", true);
        var inactivo = usuario("ADMINISTRADOR", false);
        var otroSecreto = "otro-secreto-de-pruebas-con-mas-de-32-caracteres";

        for (var token : new String[]{
                jwt(activo.id(), "ADMINISTRADOR", Duration.ofMinutes(15), otroSecreto),
                jwt(activo.id(), "ADMINISTRADOR", Duration.ofSeconds(-30), secreto),
                jwt(inactivo.id(), "ADMINISTRADOR", Duration.ofMinutes(15), secreto),
                "no-es-un-jwt"}) {
            var respuesta = mvc.perform(get("/admin").cookie(new Cookie(COOKIE, token)))
                    .andExpect(redirectedUrl("/login?vencida"))
                    .andReturn().getResponse();
            assertThat(cookieDeSesion(respuesta)).hasValueSatisfying(c -> assertThat(c)
                    .startsWith(COOKIE + "=;").contains("Max-Age=0", "Path=/", "HttpOnly", "SameSite=Strict"));
        }
    }

    @Test
    void unaSesionValidaRenuevaLaCookieConUnJwtQueValidanLosDemasServicios() throws Exception {
        var admin = usuario("ADMINISTRADOR", true);

        var respuesta = mvc.perform(get("/admin").cookie(sesion(admin, "ADMINISTRADOR")))
                .andExpect(status().isOk()).andReturn().getResponse();

        var cookie = cookieDeSesion(respuesta).orElseThrow();
        assertThat(cookie).contains("Path=/", "Max-Age=900", "HttpOnly", "SameSite=Strict").doesNotContain("Secure");
        var token = cookie.substring((COOKIE + "=").length(), cookie.indexOf(';'));
        var validada = new ValidadorJwt(secreto, Clock.systemUTC()).validar(token).orElseThrow();
        assertThat(validada.usuarioId().valor()).isEqualTo(admin.id());
        assertThat(validada.rol()).isEqualTo("ADMINISTRADOR");
        assertThat(validada.nombres()).isEqualTo("Lucía");

        var claims = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8))).build()
                .parseSignedClaims(token).getPayload();
        assertThat(claims.keySet()).containsExactlyInAnyOrder("sub", "rol", "nombres", "iat", "exp");
        assertThat(Duration.between(claims.getIssuedAt().toInstant(), claims.getExpiration().toInstant()))
                .isEqualTo(Duration.ofMinutes(15));
    }

    // ---------- Consentimiento del asistente (ADR-22, Ley 29733) ----------

    private int vigentesAsistente(long usuarioId) {
        return jdbc.queryForObject("""
                select count(*) from identidad.consentimiento
                 where usuario_id = ? and tipo = 'ASISTENTE_IA' and revocado_en is null""", Integer.class, usuarioId);
    }

    @Test
    void elClienteOtorgaYRevocaElConsentimientoDelAsistenteYVuelveASuPantalla() throws Exception {
        var cliente = usuario("CLIENTE", true);

        mvc.perform(post("/asistente/consentimiento").cookie(sesion(cliente, "CLIENTE")).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/asistente"));
        assertThat(vigentesAsistente(cliente.id())).isEqualTo(1);

        mvc.perform(post("/asistente/consentimiento/revocar").cookie(sesion(cliente, "CLIENTE")).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/asistente"));
        assertThat(vigentesAsistente(cliente.id())).isZero();
    }

    @Test
    void unAdministradorNoOtorgaElConsentimientoDelAsistente() throws Exception {
        var admin = usuario("ADMINISTRADOR", true);

        mvc.perform(post("/asistente/consentimiento").cookie(sesion(admin, "ADMINISTRADOR")).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(vigentesAsistente(admin.id())).isZero();
    }

    @Test
    void elConsentimientoDelAsistenteSeOtorgaSoloALaSesionNoAUnIdDelFormulario() throws Exception {
        var ana = usuario("CLIENTE", true);
        var luis = usuario("CLIENTE", true);

        mvc.perform(post("/asistente/consentimiento").cookie(sesion(ana, "CLIENTE")).with(csrf())
                .param("usuarioId", String.valueOf(luis.id()))).andExpect(status().is3xxRedirection());

        assertThat(vigentesAsistente(ana.id())).isEqualTo(1);
        assertThat(vigentesAsistente(luis.id())).isZero();
    }

    @Test
    void sinSesionOSinCsrfNoSeOtorgaElConsentimientoDelAsistente() throws Exception {
        var cliente = usuario("CLIENTE", true);

        mvc.perform(post("/asistente/consentimiento").with(csrf())).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mvc.perform(post("/asistente/consentimiento").cookie(sesion(cliente, "CLIENTE"))).andExpect(status().isForbidden());
        assertThat(vigentesAsistente(cliente.id())).isZero();
    }
}
