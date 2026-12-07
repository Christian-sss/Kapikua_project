package com.projects.kapikua_api.shared.seguridad;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;

/**
 * Filtro de solo validación: lee la cookie de sesión, valida el JWT y deja al usuario autenticado en el contexto de
 * seguridad. No consulta la base de datos, no renueva la cookie y no la borra; si el token no sirve, la petición sigue
 * como anónima y las reglas de acceso del servicio deciden. Solo identidad emite el token.
 */
public class JwtCookieFilter extends OncePerRequestFilter {
    public static final String COOKIE = "KAPIKUA_SESION";
    public static final String SESION_VENCIDA = "kapikua.sesionVencida";

    private final ValidadorJwt validador;
    private final SecurityContextRepository repositorioContexto = new RequestAttributeSecurityContextRepository();

    public JwtCookieFilter(ValidadorJwt validador) {
        this.validador = validador;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var token = leerCookie(request);
        if (token != null) {
            var sesion = validador.validar(token);
            if (sesion.isPresent()) {
                var principal = new UsuarioDelToken(sesion.get().usuarioId(), sesion.get().rol(), sesion.get().nombres());
                var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
                var contexto = SecurityContextHolder.createEmptyContext();
                contexto.setAuthentication(auth);
                SecurityContextHolder.setContext(contexto);
                repositorioContexto.saveContext(contexto, request, response);
            } else {
                request.setAttribute(SESION_VENCIDA, Boolean.TRUE);
            }
        }
        chain.doFilter(request, response);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        var ruta = request.getServletPath();
        return ruta.startsWith("/css/") || ruta.startsWith("/js/");
    }

    private static String leerCookie(HttpServletRequest request) {
        var cookies = request.getCookies();
        if (cookies == null) return null;
        return Arrays.stream(cookies)
                .filter(c -> COOKIE.equals(c.getName()))
                .map(Cookie::getValue)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);
    }
}
