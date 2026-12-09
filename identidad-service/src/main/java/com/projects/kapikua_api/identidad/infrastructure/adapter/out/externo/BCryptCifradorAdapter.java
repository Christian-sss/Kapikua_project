package com.projects.kapikua_api.identidad.infrastructure.adapter.out.externo;

import com.projects.kapikua_api.identidad.application.port.out.CifradorContrasenaPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Cifra y compara contraseñas con el {@code PasswordEncoder} (BCrypt, costo 10) que define la configuración de seguridad. */
@Component
class BCryptCifradorAdapter implements CifradorContrasenaPort {
    private final PasswordEncoder passwordEncoder;

    BCryptCifradorAdapter(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public String cifrar(String clave) {
        return passwordEncoder.encode(clave);
    }

    @Override
    public boolean coincide(String clave, String hash) {
        return passwordEncoder.matches(clave, hash);
    }
}
