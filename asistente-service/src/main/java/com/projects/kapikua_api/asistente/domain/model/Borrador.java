package com.projects.kapikua_api.asistente.domain.model;

import com.projects.kapikua_api.shared.UsuarioId;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Borrador de una operación (ADR-22): solo precarga la pantalla. Vence a los 15 minutos, el enlace lleva solo su
 * identificador y no es una operación a medio confirmar: la pantalla vuelve a validar y el cliente confirma con su código.
 */
public record Borrador(UUID id, UsuarioId usuarioId, Accion accion, BigDecimal monto, Integer cuotas,
                       OffsetDateTime creado, OffsetDateTime vence) {
    public static final Duration VIGENCIA = Duration.ofMinutes(15);

    public Borrador {
        if (id == null || usuarioId == null || accion == null || creado == null || vence == null) {
            throw new IllegalArgumentException("Borrador incompleto");
        }
        if (!accion.preparaOperacion()) throw new IllegalArgumentException("La acción " + accion + " no prepara operaciones");
        if (!vence.isAfter(creado)) throw new IllegalArgumentException("El borrador debe vencer después de crearse");
    }

    public static Borrador preparar(UsuarioId usuarioId, Interpretacion interpretacion, OffsetDateTime ahora) {
        return new Borrador(UUID.randomUUID(), usuarioId, interpretacion.accion(), interpretacion.monto(),
                interpretacion.cuotas(), ahora, ahora.plus(VIGENCIA));
    }

    public boolean vigente(OffsetDateTime ahora) {
        return ahora.isBefore(vence);
    }

    /** Ruta de la pantalla con el identificador del borrador y nada más. */
    public String enlace() {
        return accion.pantalla() + "?borrador=" + id;
    }
}
