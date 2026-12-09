package com.projects.kapikua_api.billetera.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.billetera.application.port.out.BorradoresAsistente;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Lee los borradores de asistente-service con su token propio (KAPIKUA_TOKEN_BORRADORES), no con el interno. Sin token
 * configurado la precarga queda apagada; si el asistente no responde, la pantalla se muestra vacía, como siempre.
 */
@Component
class BorradoresAsistenteAdapter implements BorradoresAsistente {
    private final ClienteInterno asistente;

    BorradoresAsistenteAdapter(@Value("${kapikua.asistente.url:http://localhost:8086}") String url,
                               @Value("${kapikua.borradores.token:}") String token) {
        this.asistente = token == null || token.isBlank() ? null : new ClienteInterno(url, token);
    }

    @Override
    public Optional<Borrador> leer(UsuarioId usuarioId, UUID id) {
        if (asistente == null) return Optional.empty();
        return switch (asistente.get("/internal/borradores/{id}?usuarioId={usuario}", Borrador.class, id, usuarioId.valor())) {
            case Result.Ok<Borrador, ErrorInterno> ok -> Optional.ofNullable(ok.valor());
            case Result.Err<Borrador, ErrorInterno> err -> Optional.empty();
        };
    }
}
