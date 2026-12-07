package com.projects.kapikua_api.credito.dto;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.Optional;

/** Lo que evaluación respondió a créditos (copia propia: se recibe como JSON de {@code /internal/evaluaciones}). */
public record ResultadoEvaluacion(
        Long evaluacionId,
        UsuarioId usuarioId,
        String recomendacion,
        Integer score,
        CondicionesSugeridas condiciones,
        Optional<Dinero> montoConAval,
        String motivo,
        OffsetDateTime fecha

) {
    public boolean esApta() {
        return condiciones.hayOferta();
    }

    /** Condiciones de la oferta mejorada con aval: mismas cuotas, TEA y retención, cuota recalculada. */
    public Optional<CondicionesSugeridas> condicionesConAval() {
        return montoConAval.map(condiciones::conMonto);
    }

    public boolean ofreceAval() {
        return montoConAval.isPresent();
    }

    /** Condiciones de la oferta que eligió el cliente: con aval (si existe esa opción) o sin aval. */
    public CondicionesSugeridas condicionesElegidas(boolean conAval) {
        return conAval ? condicionesConAval().orElse(condiciones) : condiciones;
    }
}
