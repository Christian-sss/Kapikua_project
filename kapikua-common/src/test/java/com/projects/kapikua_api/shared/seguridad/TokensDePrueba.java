package com.projects.kapikua_api.shared.seguridad;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;

/** Emite tokens como lo hace identidad, para probar los filtros sin depender del monolito. */
final class TokensDePrueba {
    static final String SECRETO = "secreto-de-prueba-con-mas-de-32-caracteres!";
    static final Instant AHORA = Instant.parse("2026-12-06T12:00:00Z");
    static final Clock RELOJ = Clock.fixed(AHORA, ZoneOffset.UTC);

    private TokensDePrueba() {}

    static String token(String secreto, long usuarioId, String rol, Duration vigencia) {
        SecretKey clave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(Long.toString(usuarioId))
                .claim("rol", rol)
                .issuedAt(Date.from(AHORA))
                .expiration(Date.from(AHORA.plus(vigencia)))
                .signWith(clave)
                .compact();
    }
}
