package com.projects.kapikua_api.evaluacion.domain.model;

import com.projects.kapikua_api.shared.Dinero;

import java.util.Objects;
import java.util.Optional;

public record DecisionRecomendacion(
        String recomendacion,
        CondicionesSugeridas condiciones,
        Optional<Dinero> montoConAval,
        String motivo

) {
    public DecisionRecomendacion {
        Objects.requireNonNull(recomendacion);
        Objects.requireNonNull(condiciones);
        Objects.requireNonNull(montoConAval);
        if (!condiciones.hayOferta() && (montoConAval.isPresent() || motivo == null)) {
            throw new IllegalArgumentException("Una evaluación sin oferta lleva motivo y no ofrece monto con aval");
        }
        if (montoConAval.isPresent() && !montoConAval.get().mayorQue(condiciones.monto())) {
            throw new IllegalArgumentException("El monto con aval debe mejorar la oferta sin aval");
        }
        motivo = Objects.requireNonNullElse(motivo, "");
    }
}
