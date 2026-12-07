package com.projects.kapikua_api.shared.seguridad;

import com.projects.kapikua_api.shared.UsuarioId;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Date;
import java.util.Optional;

/**
 * Valida el JWT que emite identidad (firma HMAC y vencimiento). La clave llega por variable de entorno
 * (KAPIKUA_JWT_SECRETO), la misma en todos los servicios. Solo valida: no emite tokens.
 */
public class ValidadorJwt {
    private static final String CLAIM_ROL = "rol";
    private static final String CLAIM_NOMBRES = "nombres";

    /** Usuario, rol y nombres que dice el token (los nombres son opcionales: "" si no vienen). */
    public record Sesion(UsuarioId usuarioId, String rol, String nombres) {}

    private final SecretKey clave;
    private final Clock clock;

    public ValidadorJwt(String secreto, Clock clock) {
        if (secreto == null || secreto.isBlank()) {
            throw new IllegalStateException("KAPIKUA_JWT_SECRETO es obligatorio para validar el JWT");
        }
        var bytes = secreto.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("KAPIKUA_JWT_SECRETO debe tener al menos 32 caracteres");
        }
        this.clave = Keys.hmacShaKeyFor(bytes);
        this.clock = clock;
    }

    public Optional<Sesion> validar(String token) {
        try {
            var claims = Jwts.parser()
                    .verifyWith(clave)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            var rol = claims.get(CLAIM_ROL, String.class);
            if (rol == null || rol.isBlank()) return Optional.empty();
            var nombres = claims.get(CLAIM_NOMBRES, String.class);
            return Optional.of(new Sesion(new UsuarioId(Long.valueOf(claims.getSubject())), rol, nombres == null ? "" : nombres));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
