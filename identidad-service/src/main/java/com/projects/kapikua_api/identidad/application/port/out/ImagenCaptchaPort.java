package com.projects.kapikua_api.identidad.application.port.out;

/** Dibuja el número del captcha como imagen PNG, para que no viaje como texto. */
public interface ImagenCaptchaPort {
    byte[] png(String numero);
}
