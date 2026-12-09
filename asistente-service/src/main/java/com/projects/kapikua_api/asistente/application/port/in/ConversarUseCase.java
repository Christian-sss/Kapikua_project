package com.projects.kapikua_api.asistente.application.port.in;

import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

public interface ConversarUseCase {
    /**
     * Recibe un mensaje del cliente y devuelve la respuesta. {@code usuarioId} sale del JWT validado. Sin conversación
     * ({@code conversacionId} nulo) abre una nueva.
     */
    Result<Respuesta, ErrorAsistente> enviar(UsuarioId usuarioId, Long conversacionId, String texto);

    record Respuesta(long conversacionId, Mensaje respuesta) {}
}
