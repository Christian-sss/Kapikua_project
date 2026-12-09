package com.projects.kapikua_api.identidad.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.identidad.application.port.out.GarantiasAvalPort;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Pregunta a Créditos (por REST interno) si un aval respalda un préstamo vigente antes de revocar su garantía (RN-39).
 * Si Créditos no responde, la revocación falla: no se puede asegurar que el aval esté libre.
 */
@Component
class GarantiasAvalAdapter implements GarantiasAvalPort {
    record Respalda(boolean respalda) {}

    private final ClienteInterno credito;

    GarantiasAvalAdapter(@Qualifier("credito") ClienteInterno credito) {
        this.credito = credito;
    }

    @Override
    public boolean respaldaPrestamoVigente(UsuarioId usuarioId) {
        return switch (credito.get("/internal/avales/{usuarioId}/respalda-prestamo", Respalda.class, usuarioId.valor())) {
            case Result.Ok<Respalda, ErrorInterno> ok -> ok.valor().respalda();
            case Result.Err<Respalda, ErrorInterno> err -> throw new IllegalStateException(
                    "No se pudo consultar el aval en créditos (" + err.error().tipo() + ", " + err.error().estado() + ")");
        };
    }
}
