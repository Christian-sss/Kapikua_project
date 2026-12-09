package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.BorradoresAsistente;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * ADR-22: la simulación lee el borrador que preparó el asistente para precargar monto y cuotas. Solo precarga: la
 * simulación vuelve a calcularse con las reglas de créditos y no compromete nada.
 */
@Service
public class PrecargaAsistenteService {
    public record Simulacion(BigDecimal monto, Integer cuotas) {}

    private final BorradoresAsistente borradores;

    public PrecargaAsistenteService(BorradoresAsistente borradores) {
        this.borradores = borradores;
    }

    public Optional<Simulacion> simulacion(UsuarioId usuarioId, String borrador) {
        if (borrador == null || borrador.isBlank()) return Optional.empty();
        UUID id;
        try {
            id = UUID.fromString(borrador);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return borradores.leer(usuarioId, id)
                .filter(b -> "SIMULAR_CREDITO".equals(b.accion()))
                .map(b -> new Simulacion(b.monto(), b.cuotas()));
    }
}
