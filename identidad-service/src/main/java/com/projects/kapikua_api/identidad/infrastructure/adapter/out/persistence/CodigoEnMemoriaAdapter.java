package com.projects.kapikua_api.identidad.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.identidad.application.port.out.CodigoRepositoryPort;
import com.projects.kapikua_api.identidad.domain.model.CodigoEmitido;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.CodigoError;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.Proposito;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Códigos de un solo uso en memoria: uno vigente por usuario y propósito. La regla se aplica dentro de
 * {@link ConcurrentHashMap#compute}, así cada verificación es atómica para su clave.
 */
@Component
class CodigoEnMemoriaAdapter implements CodigoRepositoryPort {
    private record Clave(UsuarioId usuarioId, Proposito proposito) {}

    private final Map<Clave, CodigoEmitido> vigentes = new ConcurrentHashMap<>();

    @Override
    public void guardar(UsuarioId usuarioId, Proposito proposito, CodigoEmitido codigo) {
        vigentes.put(new Clave(usuarioId, proposito), codigo);
    }

    @Override
    public Result<Void, CodigoError> verificar(UsuarioId usuarioId, Proposito proposito,
                                               Function<Optional<CodigoEmitido>, Result<Void, CodigoError>> regla) {
        var resultado = new AtomicReference<Result<Void, CodigoError>>();
        vigentes.compute(new Clave(usuarioId, proposito), (clave, emitido) -> {
            resultado.set(regla.apply(Optional.ofNullable(emitido)));
            return emitido == null || emitido.anulado() ? null : emitido;
        });
        return resultado.get();
    }
}
