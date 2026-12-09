package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.in.PrecargaAsistenteUseCase;
import com.projects.kapikua_api.billetera.application.port.out.BorradoresAsistente;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class PrecargaAsistenteService implements PrecargaAsistenteUseCase {
    private final BorradoresAsistente borradores;

    public PrecargaAsistenteService(BorradoresAsistente borradores) {
        this.borradores = borradores;
    }

    @Override
    public Optional<Precarga> precarga(UsuarioId usuarioId, String borrador, Operacion operacion) {
        if (borrador == null || borrador.isBlank()) return Optional.empty();
        UUID id;
        try {
            id = UUID.fromString(borrador);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return borradores.leer(usuarioId, id)
                .filter(b -> operacion.name().equals(b.accion()))
                .map(b -> new Precarga(b.monto()));
    }
}
