package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.cumplimiento.domain.error.ErrorCumplimiento;
import com.projects.kapikua_api.shared.Result;

import java.util.List;

public interface ConsultarAlertasUseCase {
    List<ResumenAlerta> pendientes();

    List<ResumenAlerta> revisadas(int limite);

    Result<DetalleAlerta, ErrorCumplimiento> detalle(Long alertaId);
}
