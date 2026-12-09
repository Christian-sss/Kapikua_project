package com.projects.kapikua_api.shared.seguridad;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.server.PathContainer;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Protege {@code /internal/**} con la cabecera {@code X-Internal-Token}. El gateway no expone estas rutas; este filtro
 * es la segunda barrera.
 * <ul>
 *   <li>El token interno (el mismo en todos los servicios) puede llamar a cualquier ruta interna.</li>
 *   <li>El token del asistente (ADR-22) es de solo lectura: vale únicamente para las consultas GET que cada servicio
 *       declara en su lista blanca. Con él, cualquier otra ruta o método responde 403.</li>
 *   <li>Sin token, o con uno desconocido, responde 401.</li>
 * </ul>
 */
public class InternalTokenFilter extends OncePerRequestFilter {
    public static final String CABECERA = "X-Internal-Token";
    public static final String PREFIJO = "/internal/";

    private final byte[] esperado;
    private final byte[] asistente;
    private final List<PathPattern> consultasAsistente;

    /** Solo el token interno: el token del asistente no se acepta en este servicio. */
    public InternalTokenFilter(String tokenInterno) {
        this(tokenInterno, null, List.of());
    }

    /**
     * @param tokenAsistente     token de solo lectura de asistente-service; vacío o nulo lo deshabilita
     * @param consultasAsistente patrones de ruta (por ejemplo {@code /internal/clientes/{id}/nivel}) que el asistente
     *                           puede consultar con GET
     */
    public InternalTokenFilter(String tokenInterno, String tokenAsistente, List<String> consultasAsistente) {
        if (tokenInterno == null || tokenInterno.isBlank()) {
            throw new IllegalStateException("El token interno es obligatorio para proteger /internal/**");
        }
        this.esperado = tokenInterno.getBytes(StandardCharsets.UTF_8);
        if (tokenAsistente == null || tokenAsistente.isBlank()) {
            this.asistente = null;
            this.consultasAsistente = List.of();
            return;
        }
        if (tokenAsistente.equals(tokenInterno)) {
            throw new IllegalStateException("El token del asistente debe ser distinto del token interno (ADR-22)");
        }
        var parser = new PathPatternParser();
        this.asistente = tokenAsistente.getBytes(StandardCharsets.UTF_8);
        this.consultasAsistente = consultasAsistente.stream().map(p -> {
            if (!p.startsWith(PREFIJO)) throw new IllegalArgumentException("Consulta del asistente fuera de /internal/: " + p);
            return parser.parse(p);
        }).toList();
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
        var bytes = recibido == null ? null : recibido.getBytes(StandardCharsets.UTF_8);
        if (bytes != null && MessageDigest.isEqual(esperado, bytes)) {
            chain.doFilter(request, response);
        } else if (bytes != null && asistente != null && MessageDigest.isEqual(asistente, bytes)) {
            if (consultaPermitida(request)) chain.doFilter(request, response);
            else response.sendError(HttpServletResponse.SC_FORBIDDEN);
        } else {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
        }
    }

    private boolean consultaPermitida(HttpServletRequest request) {
        if (!"GET".equals(request.getMethod())) return false;
        var ruta = PathContainer.parsePath(request.getServletPath());
        return consultasAsistente.stream().anyMatch(p -> p.matches(ruta));
    }
}
