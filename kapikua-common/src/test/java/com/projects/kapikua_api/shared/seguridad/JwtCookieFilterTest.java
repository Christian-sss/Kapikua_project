package com.projects.kapikua_api.shared.seguridad;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;

import static com.projects.kapikua_api.shared.seguridad.TokensDePrueba.RELOJ;
import static com.projects.kapikua_api.shared.seguridad.TokensDePrueba.SECRETO;
import static com.projects.kapikua_api.shared.seguridad.TokensDePrueba.token;
import static org.assertj.core.api.Assertions.assertThat;

class JwtCookieFilterTest {
    private final JwtCookieFilter filtro = new JwtCookieFilter(new ValidadorJwt(SECRETO, RELOJ));

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private record Resultado(MockHttpServletRequest request, MockHttpServletResponse response, boolean paso,
                             Object principal) {}

    private Resultado ejecutar(String ruta, Cookie... cookies) throws Exception {
        var request = new MockHttpServletRequest("GET", ruta);
        request.setServletPath(ruta);
        if (cookies.length > 0) request.setCookies(cookies);
        var response = new MockHttpServletResponse();
        var cadena = new MockFilterChain();
        var principal = new Object[1];
        // Se lee el contexto dentro de la cadena, porque el filtro lo limpia o lo deja según su diseño.
        filtro.doFilter(request, response, (req, res) -> {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            principal[0] = auth == null ? null : auth.getPrincipal();
            cadena.doFilter(req, res);
        });
        return new Resultado(request, response, cadena.getRequest() != null, principal[0]);
    }

    @Test
    void conCookieValidaAutenticaAlUsuarioConSuRol() throws Exception {
        var cookie = new Cookie(JwtCookieFilter.COOKIE, token(SECRETO, 7, "ADMINISTRADOR", Duration.ofMinutes(15)));
        var r = ejecutar("/admin/panel", cookie);
        assertThat(r.paso()).isTrue();
        assertThat(r.principal()).isInstanceOf(UsuarioDelToken.class);
        var usuario = (UsuarioDelToken) r.principal();
        assertThat(usuario.usuarioId().valor()).isEqualTo(7L);
        assertThat(usuario.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ADMINISTRADOR");
        assertThat(r.response().getHeaders("Set-Cookie")).as("solo valida: no renueva la cookie").isEmpty();
    }

    @Test
    void sinCookieLaPeticionSigueComoAnonima() throws Exception {
        var r = ejecutar("/billetera");
        assertThat(r.paso()).isTrue();
        assertThat(r.principal()).isNull();
        assertThat(r.request().getAttribute(JwtCookieFilter.SESION_VENCIDA)).isNull();
    }

    @Test
    void conTokenInvalidoSigueAnonimaYMarcaLaSesionVencida() throws Exception {
        var r = ejecutar("/billetera", new Cookie(JwtCookieFilter.COOKIE, "basura"));
        assertThat(r.paso()).isTrue();
        assertThat(r.principal()).isNull();
        assertThat(r.request().getAttribute(JwtCookieFilter.SESION_VENCIDA)).isEqualTo(Boolean.TRUE);
        assertThat(r.response().getHeaders("Set-Cookie")).isEmpty();
    }

    @Test
    void ignoraOtrasCookiesYLosRecursosEstaticos() throws Exception {
        var valida = token(SECRETO, 7, "CLIENTE", Duration.ofMinutes(15));
        assertThat(ejecutar("/billetera", new Cookie("OTRA", valida)).principal()).isNull();
        assertThat(ejecutar("/css/app.css", new Cookie(JwtCookieFilter.COOKIE, valida)).principal()).isNull();
    }
}
