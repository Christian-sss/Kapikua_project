package com.projects.kapikua_api.asistente.application.port.in;

import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.List;

public interface ConsultarConversacionesUseCase {
    Result<Estado, ErrorAsistente> estado(UsuarioId usuarioId);

    List<Resumen> listar(UsuarioId usuarioId);

    Result<Detalle, ErrorAsistente> ver(UsuarioId usuarioId, long conversacionId);

    record Estado(boolean consentimiento, int mensajesDiarios, int mensajesRestantes) {}

    /** {@code titulo}: el comienzo del primer mensaje del cliente. */
    record Resumen(long id, String titulo, OffsetDateTime actualizada) {}

    record Detalle(long id, List<Mensaje> mensajes) {}
}
