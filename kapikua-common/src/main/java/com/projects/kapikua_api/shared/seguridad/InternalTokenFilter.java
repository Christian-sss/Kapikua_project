package com.projects.kapikua_api.shared.seguridad;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Protege {@code /internal/**} con la cabecera {@code X-Internal-Token}. El secreto es el mismo en todos los servicios
 * (variable de entorno). El gateway no expone estas rutas; este filtro es la segunda barrera.
 */
public class InternalTokenFilter extends OncePerRequestFilter {
    public static final String CABECERA = "X-Internal-Token";
    public static final String PREFIJO = "/internal/";

    private final byte[] esperado;

    public InternalTokenFilter(String tokenInterno) {
        if (tokenInterno == null || tokenInterno.isBlank()) {
            throw new IllegalStateException("El token interno es obligatorio para proteger /internal/**");
        }
        this.esperado = tokenInterno.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        var ruta = request.getServletPath();
        return !(ruta.startsWith(PREFIJO) || ruta.equals("/internal"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var recibido = request.getHeader(CABECERA);
        if (recibido != null && MessageDigest.isEqual(esperado, recibido.getBytes(StandardCharsets.UTF_8))) {
            chain.doFilter(request, response);
        } else {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
        }
    }
}
