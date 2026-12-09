package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.Proposito;

/** Código de un solo uso (OTP) para confirmar una operación de billetera o crédito. */
public interface GenerarCodigoUseCase {
    String generar(UsuarioId usuarioId, Proposito proposito, String detalleOperacion);
}
