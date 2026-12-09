package com.projects.kapikua_api.identidad.application.port.in;

/** Un reto de captcha listo para la página: su identificador y la imagen PNG en base64. El número nunca viaja como texto. */
public record CaptchaGenerado(String id, String imagenBase64) {}
