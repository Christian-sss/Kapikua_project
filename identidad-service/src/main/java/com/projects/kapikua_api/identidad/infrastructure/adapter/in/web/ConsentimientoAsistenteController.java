package com.projects.kapikua_api.identidad.infrastructure.adapter.in.web;

import com.projects.kapikua_api.identidad.application.port.in.OtorgarConsentimientoUseCase;
import com.projects.kapikua_api.identidad.application.port.in.RevocarConsentimientoUseCase;
import com.projects.kapikua_api.identidad.infrastructure.config.SecurityUser;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * El cliente otorga o revoca, desde la pantalla del asistente, el consentimiento específico para usarlo (ADR-22, Ley
 * 29733). Lo atiende identidad porque es la dueña de {@code identidad.consentimiento}; asistente-service solo lo lee,
 * con su token de solo lectura. El usuario sale de la sesión, nunca del formulario.
 */
@Controller
class ConsentimientoAsistenteController {
    private final OtorgarConsentimientoUseCase otorgar;
    private final RevocarConsentimientoUseCase revocar;

    ConsentimientoAsistenteController(OtorgarConsentimientoUseCase otorgar, RevocarConsentimientoUseCase revocar) {
        this.otorgar = otorgar;
        this.revocar = revocar;
    }

    @PostMapping("/asistente/consentimiento")
    String otorgar(@AuthenticationPrincipal SecurityUser usuario) {
        otorgar.otorgar(usuario.usuarioId(), TipoConsentimiento.ASISTENTE_IA);
        return "redirect:/asistente";
    }

    @PostMapping("/asistente/consentimiento/revocar")
    String revocar(@AuthenticationPrincipal SecurityUser usuario) {
        revocar.revocar(usuario.usuarioId(), TipoConsentimiento.ASISTENTE_IA);
        return "redirect:/asistente";
    }
}
