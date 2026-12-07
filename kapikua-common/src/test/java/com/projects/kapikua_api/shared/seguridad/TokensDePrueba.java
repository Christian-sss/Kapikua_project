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

/** Emite tokens como lo hace identidad, para probar los filtros sin depender de otro servicio. */
final class TokensDePrueba {
    static final String SECRETO = "secreto-de-prueba-con-mas-de-32-caracteres!";
    static final Instant AHORA = Instant.parse("2026-12-06T12:00:00Z");
    static final Clock RELOJ = Clock.fixed(AHORA, ZoneOffset.UTC);

    private TokensDePrueba() {}

    static String token(String secreto, long usuarioId, String rol, Duration vigencia) {
        return token(secreto, usuarioId, rol, null, vigencia);
    }

    /** Con el claim opcional {@code nombres} que identidad agrega al emitir. */
    static String token(String secreto, long usuarioId, String rol, String nombres, Duration vigencia) {
        SecretKey clave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
        var constructor = Jwts.builder()
                .subject(Long.toString(usuarioId))
                .claim("rol", rol);
        if (nombres != null) constructor.claim("nombres", nombres);
        return constructor
                .issuedAt(Date.from(AHORA))
                .expiration(Date.from(AHORA.plus(vigencia)))
                .signWith(clave)
                .compact();
    }
}
