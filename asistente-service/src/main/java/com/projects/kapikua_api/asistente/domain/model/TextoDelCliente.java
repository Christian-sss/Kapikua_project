package com.projects.kapikua_api.asistente.domain.model;

import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.shared.Result;

/** Lo que escribe el cliente, ya revisado: sin espacios sobrantes ni caracteres de control, y con largo acotado. */
public final class TextoDelCliente {
    public static final int LONGITUD_MAXIMA = 500;

    private TextoDelCliente() {}

    public static Result<String, ErrorAsistente> validar(String crudo) {
        if (crudo == null) return rechazo("Escribe tu mensaje.");
        var limpio = crudo.replaceAll("\\p{Cntrl}", " ").replaceAll(" {2,}", " ").strip();
        if (limpio.isEmpty()) return rechazo("Escribe tu mensaje.");
        if (limpio.length() > LONGITUD_MAXIMA) {
            return rechazo("Tu mensaje es muy largo: usa " + LONGITUD_MAXIMA + " caracteres o menos.");
        }
        return Result.ok(limpio);
    }

    private static Result<String, ErrorAsistente> rechazo(String motivo) {
        return Result.err(new ErrorAsistente.MensajeInvalido(motivo));
    }
}
