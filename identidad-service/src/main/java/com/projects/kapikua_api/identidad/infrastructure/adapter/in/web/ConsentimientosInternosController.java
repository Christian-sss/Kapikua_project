package com.projects.kapikua_api.identidad.infrastructure.adapter.in.web;

import com.projects.kapikua_api.identidad.application.port.in.ConsultarGarantiasAvalUseCase;
import com.projects.kapikua_api.identidad.application.port.in.OtorgarConsentimientoUseCase;
import com.projects.kapikua_api.identidad.application.port.in.ConsultarConsentimientosUseCase;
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
 * Deciden los casos de uso de consentimientos.
 */
@RestController
class ConsentimientosInternosController {
    record Vigentes(Set<TipoConsentimiento> vigentes) {}

    record Garantia(boolean vigente) {}

    record Otorgar(TipoConsentimiento tipo) {}

    private final ConsultarConsentimientosUseCase consultas;
    private final OtorgarConsentimientoUseCase consentimientos;
    private final ConsultarGarantiasAvalUseCase garantias;

    ConsentimientosInternosController(ConsultarConsentimientosUseCase consultas,
                                      OtorgarConsentimientoUseCase consentimientos,
                                      ConsultarGarantiasAvalUseCase garantias) {
        this.consultas = consultas;
        this.consentimientos = consentimientos;
        this.garantias = garantias;
    }

    @GetMapping("/internal/consentimientos/{usuarioId}")
    ResponseEntity<Vigentes> vigentes(@PathVariable Long usuarioId) {
        return consultas.consentimientosVigentes(new UsuarioId(usuarioId)).map(v -> ResponseEntity.ok(new Vigentes(v)))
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
        return garantias.garantiaAvalVigente(new UsuarioId(usuarioId))
                .map(vigente -> ResponseEntity.ok(new Garantia(vigente)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
