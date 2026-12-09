package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.identidad.domain.error.RegistroError;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

/** Registro de clientes (CU-01). */
public interface RegistrarClienteUseCase {
    Result<UsuarioId, RegistroError> registrar(SolicitudRegistro solicitud);
}
