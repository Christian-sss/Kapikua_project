package com.projects.kapikua_api.identidad.application.port.in;

/** Entrega un reto de captcha nuevo para el formulario de inicio de sesión (RNF-18). */
public interface GenerarCaptchaUseCase {
    CaptchaGenerado nuevo();
}
