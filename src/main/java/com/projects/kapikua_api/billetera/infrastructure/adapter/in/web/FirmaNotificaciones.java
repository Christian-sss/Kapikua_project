package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

/**
 * Firma HMAC-SHA256 de las notificaciones de los proveedores (ADR-04). Se firma "sello.cuerpo", donde el sello es el
 * instante en segundos que viaja en la cabecera X-Timestamp. Cada proveedor tiene su propio secreto.
 */
@Component
public class FirmaNotificaciones {
    @ConfigurationProperties(prefix = "kapikua.notificaciones")
    public record Secretos(Map<String, String> secretos) {
        public Secretos {
            secretos = secretos == null ? Map.of() : Map.copyOf(secretos);
        }
    }

    @Configuration
    @EnableConfigurationProperties(Secretos.class)
    static class Configuracion {
    }

    private final Map<String, String> secretos;

    public FirmaNotificaciones(Secretos configuracion) {
        this.secretos = configuracion.secretos();
    }

    public boolean conoce(String proveedor) {
        var secreto = secretos.get(proveedor);
        return secreto != null && !secreto.isBlank();
    }

    public Optional<String> firmar(String proveedor, long sello, String cuerpo) {
        if (!conoce(proveedor)) return Optional.empty();
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretos.get(proveedor).getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            var firma = mac.doFinal((sello + "." + cuerpo).getBytes(StandardCharsets.UTF_8));
            return Optional.of(HexFormat.of().formatHex(firma));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 no disponible", e);
        }
    }

    /** Compara en tiempo constante para no filtrar la firma por el tiempo de respuesta. */
    public boolean esValida(String proveedor, long sello, String cuerpo, String firma) {
        if (firma == null) return false;
        return firmar(proveedor, sello, cuerpo)
                .map(esperada -> MessageDigest.isEqual(esperada.getBytes(StandardCharsets.UTF_8),
                        firma.strip().toLowerCase().getBytes(StandardCharsets.UTF_8)))
                .orElse(false);
    }
}
