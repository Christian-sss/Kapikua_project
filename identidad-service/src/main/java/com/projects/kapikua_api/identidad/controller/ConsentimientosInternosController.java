package com.projects.kapikua_api.identidad.controller;

import com.projects.kapikua_api.identidad.service.ConsentimientoService;
import com.projects.kapikua_api.identidad.service.IdentidadService;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * Consentimientos y garantía del aval para los demás servicios (X-Internal-Token; el gateway no los expone).
 * {@code ConsentimientoService} y {@code IdentidadService} siguen siendo quienes deciden.
 */
@RestController
class ConsentimientosInternosController {
    record Vigentes(Set<TipoConsentimiento> vigentes) {}

    record Garantia(boolean vigente) {}

    record Otorgar(TipoConsentimiento tipo) {}

    private final IdentidadService identidad;
    private final ConsentimientoService consentimientos;

    ConsentimientosInternosController(IdentidadService identidad, ConsentimientoService consentimientos) {
        this.identidad = identidad;
        this.consentimientos = consentimientos;
    }

    @GetMapping("/internal/consentimientos/{usuarioId}")
    ResponseEntity<Vigentes> vigentes(@PathVariable Long usuarioId) {
        return identidad.consentimientosVigentes(new UsuarioId(usuarioId)).map(v -> ResponseEntity.ok(new Vigentes(v)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Registra el consentimiento con la versión de textos vigente. 204 si se registró; 404 si el usuario no existe. */
    @PostMapping("/internal/consentimientos/{usuarioId}")
    ResponseEntity<Void> otorgar(@PathVariable Long usuarioId, @RequestBody Otorgar cuerpo) {
        return consentimientos.otorgar(new UsuarioId(usuarioId), cuerpo.tipo())
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    /** RN-39: la garantía del aval incluye su autorización de retención. */
    @GetMapping("/internal/garantias-aval/{usuarioId}")
    ResponseEntity<Garantia> garantiaAval(@PathVariable Long usuarioId) {
        return identidad.consentimientosVigentes(new UsuarioId(usuarioId))
                .map(v -> ResponseEntity.ok(new Garantia(v.contains(TipoConsentimiento.GARANTIA_AVAL))))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
