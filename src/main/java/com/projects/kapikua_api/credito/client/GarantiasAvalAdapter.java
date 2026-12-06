package com.projects.kapikua_api.credito.client;

import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.identidad.client.GarantiasAval;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Component;

/** Responde a Identidad si un aval respalda un préstamo vigente (RN-39). */
@Component
class GarantiasAvalAdapter implements GarantiasAval {
    private final PrestamoRepository prestamos;

    GarantiasAvalAdapter(PrestamoRepository prestamos) {
        this.prestamos = prestamos;
    }

    @Override
    public boolean respaldaPrestamoVigente(UsuarioId usuarioId) {
        return !prestamos.idsQueRespalda(usuarioId).isEmpty();
    }
}
