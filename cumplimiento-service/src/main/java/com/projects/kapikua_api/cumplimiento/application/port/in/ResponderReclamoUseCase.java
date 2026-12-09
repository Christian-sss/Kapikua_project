package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.cumplimiento.domain.error.ErrorCumplimiento;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

public interface ResponderReclamoUseCase {
    Result<Void, ErrorCumplimiento> responder(Long reclamoId, UsuarioId administrador, String respuesta);

    /** Una sola prórroga por reclamo: suma otro plazo de días hábiles. */
    Result<Void, ErrorCumplimiento> prorrogar(Long reclamoId, String justificacion);
}
