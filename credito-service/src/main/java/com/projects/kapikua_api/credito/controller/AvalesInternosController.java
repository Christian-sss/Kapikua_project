package com.projects.kapikua_api.credito.controller;

import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Responde a identidad-service si un aval respalda un préstamo vigente o en mora (RN-39), antes de que revoque su
 * garantía. X-Internal-Token; el gateway no lo expone.
 */
@RestController
class AvalesInternosController {
    record Respalda(boolean respalda) {}

    private final PrestamoRepository prestamos;

    AvalesInternosController(PrestamoRepository prestamos) {
        this.prestamos = prestamos;
    }

    @GetMapping("/internal/avales/{usuarioId}/respalda-prestamo")
    Respalda respaldaPrestamo(@PathVariable Long usuarioId) {
        return new Respalda(!prestamos.idsQueRespalda(new UsuarioId(usuarioId)).isEmpty());
    }
}
