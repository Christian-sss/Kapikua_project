package com.projects.kapikua_api.identidad.application.service;

import com.projects.kapikua_api.identidad.application.port.in.CaptchaGenerado;
import com.projects.kapikua_api.identidad.application.port.in.GenerarCaptchaUseCase;
import com.projects.kapikua_api.identidad.application.port.in.ResolverCaptchaUseCase;
import com.projects.kapikua_api.identidad.application.port.out.ImagenCaptchaPort;
import com.projects.kapikua_api.identidad.application.port.out.RetoCaptchaRepositoryPort;
import com.projects.kapikua_api.identidad.domain.model.RetoCaptcha;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/**
 * Captcha numérico del inicio de sesión: frena los intentos automatizados de adivinar contraseñas (RNF-18).
 * El número se entrega solo como imagen y cada reto sirve una sola vez, acierte o no el usuario.
 */
@Service
public class CaptchaService implements GenerarCaptchaUseCase, ResolverCaptchaUseCase {
    private final RetoCaptchaRepositoryPort retos;
    private final ImagenCaptchaPort imagenes;
    private final SecureRandom aleatorio = new SecureRandom();
    private final Duration vigencia;
    private final Clock clock;

    public CaptchaService(RetoCaptchaRepositoryPort retos, ImagenCaptchaPort imagenes,
                          @Value("${kapikua.captcha.minutos:5}") long minutos, Clock clock) {
        this.retos = retos;
        this.imagenes = imagenes;
        this.vigencia = Duration.ofMinutes(minutos);
        this.clock = clock;
    }

    @Override
    public CaptchaGenerado nuevo() {
        var ahora = clock.instant();
        var reto = RetoCaptcha.nuevo(aleatorio, ahora, vigencia);
        var id = UUID.randomUUID().toString();
        retos.guardar(id, reto, ahora);
        return new CaptchaGenerado(id, Base64.getEncoder().encodeToString(imagenes.png(reto.numero())));
    }

    /** Consume el reto: una respuesta equivocada también lo anula y obliga a pedir otro. */
    @Override
    public boolean validar(String id, String respuesta) {
        if (id == null || respuesta == null) return false;
        return retos.retirar(id).map(reto -> reto.acepta(respuesta, clock.instant())).orElse(false);
    }
}
