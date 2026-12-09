package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;

public interface OtorgarConsentimientoUseCase {
    /** Registra el consentimiento con la versión de textos vigente; {@code false} si el usuario no existe. */
    boolean otorgar(UsuarioId usuarioId, TipoConsentimiento tipo);
}
