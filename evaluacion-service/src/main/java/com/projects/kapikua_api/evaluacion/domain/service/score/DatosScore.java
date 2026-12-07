package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.CobrosDelPeriodo;
import com.projects.kapikua_api.evaluacion.domain.model.HistorialCrediticio;
import com.projects.kapikua_api.evaluacion.domain.model.InformeCentral;
import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Lo que los factores del score necesitan saber del solicitante y de la cuota que pide.
 */
public record DatosScore(
        CobrosDelPeriodo cobros,
        InformeCentral central,
        HistorialCrediticio historial,
        Dinero cuotaPedida,
        BigDecimal cuotaMaxima
) {
    public DatosScore {
        Objects.requireNonNull(cobros);
        Objects.requireNonNull(central);
        Objects.requireNonNull(historial);
        Objects.requireNonNull(cuotaPedida);
        Objects.requireNonNull(cuotaMaxima);
    }
}
