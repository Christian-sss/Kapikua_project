package com.projects.kapikua_api.evaluacion.domain.model;

import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Objects;

/**
 * Prueba de que un aval pasó la evaluación: lo construye {@code PoliticaCredito.evaluarAval}
 * cuando la identidad está validada, la clasificación SBS es NORMAL y no está bloqueado.
 * Guarda los datos con los que se aceptó, como evidencia de la decisión.
 */
public record AvalCalificado(UsuarioId avalId, ClasificacionSbs clasificacion, int maxDiasAtraso) {
    public AvalCalificado {
        Objects.requireNonNull(avalId);
        Objects.requireNonNull(clasificacion);
    }
}
