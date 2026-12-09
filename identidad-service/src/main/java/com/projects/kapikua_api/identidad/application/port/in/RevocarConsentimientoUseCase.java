package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.identidad.domain.error.ConsentimientoError;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;

public interface RevocarConsentimientoUseCase {
    /** La garantía del aval no se revoca mientras respalda un préstamo vigente (RN-39). */
    Result<Void, ConsentimientoError> revocar(UsuarioId usuarioId, TipoConsentimiento tipo);
}
