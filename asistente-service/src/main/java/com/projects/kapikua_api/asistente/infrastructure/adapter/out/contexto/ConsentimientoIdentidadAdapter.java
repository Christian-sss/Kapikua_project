package com.projects.kapikua_api.asistente.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.asistente.application.port.out.ConsentimientoAsistente;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Consulta a identidad si el cliente otorgó el consentimiento del asistente. Habla con el token de solo lectura
 * ({@code KAPIKUA_TOKEN_ASISTENTE}) y solo con GET: identidad solo le deja leer los consentimientos (ADR-22).
 */
@Component
class ConsentimientoIdentidadAdapter implements ConsentimientoAsistente {
    record Vigentes(Set<TipoConsentimiento> vigentes) {}

    private final ClienteInterno identidad;

    ConsentimientoIdentidadAdapter(@Value("${kapikua.identidad.url}") String url,
                                   @Value("${kapikua.interno.token-asistente:}") String tokenAsistente) {
        if (tokenAsistente == null || tokenAsistente.isBlank()) {
            throw new IllegalStateException("KAPIKUA_TOKEN_ASISTENTE es obligatorio para consultar a los demás servicios");
        }
        this.identidad = new ClienteInterno(url, tokenAsistente);
    }

    @Override
    public Result<Boolean, ErrorAsistente> vigente(UsuarioId usuarioId) {
        return switch (identidad.get("/internal/consentimientos/{usuarioId}", Vigentes.class, usuarioId.valor())) {
            case Result.Ok<Vigentes, ErrorInterno> ok ->
                    Result.ok(ok.valor() != null && ok.valor().vigentes().contains(TipoConsentimiento.ASISTENTE_IA));
            case Result.Err<Vigentes, ErrorInterno> err -> err.error().estado() == 404
                    ? Result.ok(false)
                    : Result.err(new ErrorAsistente.ConsentimientoNoVerificable());
        };
    }
}
