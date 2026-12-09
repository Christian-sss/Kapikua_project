package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.CodigoError;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.Proposito;

public interface ValidarCodigoUseCase {
    Result<Void, CodigoError> validar(UsuarioId usuarioId, Proposito proposito, String detalleOperacion, String codigo);
}
