package com.projects.kapikua_api.asistente.application.service;

import com.projects.kapikua_api.asistente.application.port.in.LeerBorradorUseCase;
import com.projects.kapikua_api.asistente.application.port.out.BorradorRepositoryPort;
import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
public class BorradoresService implements LeerBorradorUseCase {
    private final BorradorRepositoryPort borradores;
    private final Clock clock;

    public BorradoresService(BorradorRepositoryPort borradores, Clock clock) {
        this.borradores = borradores;
        this.clock = clock;
    }

    @Override
    public Optional<Borrador> leer(UUID id, UsuarioId usuarioId) {
        return borradores.vigente(id, usuarioId, OffsetDateTime.now(clock));
    }
}
