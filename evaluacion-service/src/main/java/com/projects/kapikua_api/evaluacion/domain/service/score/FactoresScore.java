package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;

import java.util.List;

/**
 * Los factores que componen el score, en el orden en que se muestran y se guardan.
 * Para agregar un factor: crear su clase en este paquete, agregar su ponderación en
 * {@link ConfiguracionFactoresScore.PonderacionesScore} y sumarlo a {@link #FACTORES}.
 */
public final class FactoresScore {
    private static final List<FactorScore> FACTORES = List.of(
            new FactorRegularidadCobros(),
            new FactorHolguraCuota(),
            new FactorHistorialKapikua(),
            new FactorPagadoresDistintos(),
            new FactorAntiguedadBilletera(),
            new FactorClasificacionSbs());

    private FactoresScore() {
    }

    public static List<FactorEvaluado> evaluar(DatosScore datos, ConfiguracionFactoresScore configuracion) {
        return FACTORES.stream().map(factor -> factor.evaluar(datos, configuracion)).toList();
    }
}
