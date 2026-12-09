package com.projects.kapikua_api.identidad.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.random.RandomGenerator;

/**
 * Regla del captcha numérico del inicio de sesión (RNF-18): un número de {@value #DIGITOS} dígitos que vence y se
 * compara en tiempo constante. Que sirva una sola vez lo asegura quien lo guarda: lo retira antes de compararlo.
 * La imagen no es parte de la regla.
 */
public final class RetoCaptcha {
    public static final int DIGITOS = 5;

    private final String numero;
    private final Instant vence;

    private RetoCaptcha(String numero, Instant vence) {
        this.numero = numero;
        this.vence = vence;
    }

    public static RetoCaptcha nuevo(RandomGenerator aleatorio, Instant ahora, Duration vigencia) {
        var numero = String.format("%0" + DIGITOS + "d", aleatorio.nextInt((int) Math.pow(10, DIGITOS)));
        return new RetoCaptcha(numero, ahora.plus(vigencia));
    }

    public String numero() {
        return numero;
    }

    public Instant vence() {
        return vence;
    }

    public boolean vencido(Instant ahora) {
        return !ahora.isBefore(vence);
    }

    /** La respuesta acierta si el reto no venció y es el mismo número (se ignoran los espacios de los extremos). */
    public boolean acepta(String respuesta, Instant ahora) {
        if (respuesta == null || vencido(ahora)) return false;
        return MessageDigest.isEqual(numero.getBytes(StandardCharsets.UTF_8),
                respuesta.trim().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String toString() {
        return "RetoCaptcha[numero=*****, vence=" + vence + "]";
    }
}
