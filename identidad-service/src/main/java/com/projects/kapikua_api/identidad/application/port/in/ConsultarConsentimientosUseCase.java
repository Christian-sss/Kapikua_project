package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;

import java.util.Optional;
import java.util.Set;

public interface ConsultarConsentimientosUseCase {
    /** Tipos de consentimiento que el usuario tiene vigentes ({@code Optional.empty()} si el usuario no existe). */
    Optional<Set<TipoConsentimiento>> consentimientosVigentes(UsuarioId usuarioId);

    boolean consentimientoVigente(UsuarioId usuarioId, TipoConsentimiento tipo);
}
