package com.projects.kapikua_api.identidad.application.port.out;

import com.projects.kapikua_api.identidad.domain.model.RetoCaptcha;

import java.time.Instant;
import java.util.Optional;

/** Los retos de captcha pendientes de respuesta. */
public interface RetoCaptchaRepositoryPort {
    /** Guarda el reto; antes descarta los vencidos a {@code ahora}. */
    void guardar(String id, RetoCaptcha reto, Instant ahora);

    /** Saca el reto: cada uno sirve una sola vez, acierte o no quien responde. */
    Optional<RetoCaptcha> retirar(String id);
}
