package com.projects.kapikua_api.administracion;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

/** {@code GET /internal/clientes/niveles?ids=} de evaluacion-service. Sin respuesta no hay reporte: la falla sube. */
@Component
class NivelesClientesRest implements NivelesClientes {
    private static final ParameterizedTypeReference<Map<String, Integer>> NIVELES = new ParameterizedTypeReference<>() {};

    private final ClienteInterno evaluacion;

    NivelesClientesRest(@Qualifier("evaluacion") ClienteInterno evaluacion) {
        this.evaluacion = evaluacion;
    }

    @Override
    public Map<Long, Integer> de(Collection<Long> usuarioIds) {
        if (usuarioIds.isEmpty()) return Map.of();
        var ids = usuarioIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        return switch (evaluacion.get("/internal/clientes/niveles?ids={ids}", NIVELES, ids)) {
            case Result.Ok<Map<String, Integer>, ErrorInterno> ok -> ok.valor().entrySet().stream()
                    .collect(Collectors.toMap(e -> Long.valueOf(e.getKey()), Map.Entry::getValue));
            case Result.Err<Map<String, Integer>, ErrorInterno> err ->
                    throw new IllegalStateException("No se pudieron leer los niveles: " + err.error().mensaje());
        };
    }
}
