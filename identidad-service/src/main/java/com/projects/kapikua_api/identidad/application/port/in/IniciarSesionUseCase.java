package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.identidad.domain.error.AutenticacionError;
import com.projects.kapikua_api.shared.Result;

/** Inicio de sesión con correo o DNI y contraseña. El captcha (RNF-18) se resuelve antes, con {@link ResolverCaptchaUseCase}. */
public interface IniciarSesionUseCase {
    Result<SesionEmitida, AutenticacionError> autenticar(String correoODni, String contrasena);
}
