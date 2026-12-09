package com.projects.kapikua_api.asistente.application;

import com.projects.kapikua_api.asistente.application.port.out.BorradorRepositoryPort;
import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

class BorradoresEnMemoria implements BorradorRepositoryPort {
    final Map<UUID, Borrador> guardados = new LinkedHashMap<>();

    @Override
    public void guardar(Borrador borrador) {
        guardados.put(borrador.id(), borrador);
    }

    @Override
    public Optional<Borrador> vigente(UUID id, UsuarioId usuarioId, OffsetDateTime ahora) {
        return Optional.ofNullable(guardados.get(id)).filter(b -> b.usuarioId().equals(usuarioId) && b.vigente(ahora));
    }

    @Override
    public int purgarVencidosAntesDe(OffsetDateTime limite) {
        var antes = guardados.size();
        guardados.values().removeIf(b -> b.vence().isBefore(limite));
        return antes - guardados.size();
    }

    Borrador unico() {
        return guardados.values().stream().reduce((a, b) -> { throw new AssertionError("hay más de un borrador"); })
                .orElseThrow(() -> new AssertionError("no hay borrador"));
    }
}
