package com.projects.kapikua_api.identidad.application.port.out;

/** Cifrado de contraseñas (RNF-01). La implementación es BCrypt, en un adaptador. */
public interface CifradorContrasenaPort {
    String cifrar(String clave);

    boolean coincide(String clave, String hash);
}
