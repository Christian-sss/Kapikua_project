package com.projects.kapikua_api.identidad.application.port.in;

/** Consume el reto: acierte o no, el reto ya no sirve otra vez. */
public interface ResolverCaptchaUseCase {
    boolean validar(String id, String respuesta);
}
