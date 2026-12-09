package com.projects.kapikua_api.asistente.application.port.in;

import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

public interface BorrarConversacionesUseCase {
    Result<Void, ErrorAsistente> borrar(UsuarioId usuarioId, long conversacionId);

    int borrarTodas(UsuarioId usuarioId);

    /** Purga lo que pasó el plazo de conservación (la dispara el programador, una vez al día). */
    int purgarVencidas();
}
