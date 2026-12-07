package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;

/**
 * Un factor del score crediticio (patrón Strategy). Cada implementación calcula su puntaje de 0 a 100,
 * describe el dato que usó y toma su ponderación de la configuración vigente.
 */
public interface FactorScore {

    FactorEvaluado evaluar(
            DatosScore datos,
            ConfiguracionFactoresScore configuracion);
}
