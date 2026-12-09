package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.cumplimiento.domain.error.ErrorCumplimiento;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.List;

public interface ConsultarReclamosUseCase {
    List<VistaReclamo> deUsuario(UsuarioId usuarioId);

    /** El reclamo de ese usuario; el de otro se trata como inexistente. */
    Result<VistaReclamo, ErrorCumplimiento> delUsuario(UsuarioId usuarioId, Long reclamoId);

    List<VistaReclamo> pendientes();

    List<VistaReclamo> atendidos(int limite);

    Result<VistaReclamo, ErrorCumplimiento> detalle(Long reclamoId);
}
