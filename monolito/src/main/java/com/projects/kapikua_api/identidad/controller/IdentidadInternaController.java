package com.projects.kapikua_api.identidad.controller;

import com.projects.kapikua_api.identidad.dto.DatosIdentidad;
import com.projects.kapikua_api.identidad.service.IdentidadService;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** API interna de identidad para los demás servicios (X-Internal-Token; el gateway no la expone). */
@RestController
class IdentidadInternaController {
    private final IdentidadService identidad;

    IdentidadInternaController(IdentidadService identidad) {
        this.identidad = identidad;
    }

    /** Datos del usuario (incluido el DNI y su versión enmascarada): lo que hoy da {@code IdentidadService.porId}. */
    @GetMapping("/internal/usuarios/{id}")
    ResponseEntity<DatosIdentidad> usuario(@PathVariable Long id) {
        return identidad.porId(new UsuarioId(id)).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
