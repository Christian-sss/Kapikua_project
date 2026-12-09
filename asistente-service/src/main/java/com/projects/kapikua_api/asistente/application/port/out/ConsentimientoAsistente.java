package com.projects.kapikua_api.asistente.application.port.out;

import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

/** Consentimiento {@code ASISTENTE_IA} del cliente, que vive en identidad. Solo se consulta: otorgarlo es de identidad. */
public interface ConsentimientoAsistente {
    Result<Boolean, ErrorAsistente> vigente(UsuarioId usuarioId);
}
