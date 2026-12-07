package com.projects.kapikua_api.evaluacion.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;

public interface ActualizarHistorialUseCase {
    /** Al registrarse el usuario: abre su historial en el nivel 0. Si ya existe no hace nada. */
    void abrirHistorial(UsuarioId usuarioId);

    void registrarDesembolso(UsuarioId usuarioId);

    void registrarAtraso(UsuarioId usuarioId, int dias);

    void registrarCreditoPagado(UsuarioId usuarioId, boolean pagadoPorAval);

    void registrarReembolsoAval(UsuarioId usuarioId);
}
