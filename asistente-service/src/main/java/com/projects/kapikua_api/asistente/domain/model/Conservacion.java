package com.projects.kapikua_api.asistente.domain.model;

import java.time.OffsetDateTime;

/** Plazo de conservación de las conversaciones (ADR-22: 90 días, configurable). */
public record Conservacion(int dias) {
    public Conservacion {
        if (dias < 1) throw new IllegalArgumentException("La conservación debe ser de al menos 1 día");
    }

    /** Lo que se actualizó antes de esta fecha ya no se muestra ni se conserva. */
    public OffsetDateTime vigenteDesde(OffsetDateTime ahora) {
        return ahora.minusDays(dias);
    }
}
