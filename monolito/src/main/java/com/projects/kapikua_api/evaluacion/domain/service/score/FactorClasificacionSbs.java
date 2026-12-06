package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;

import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.redondear;

/** Clasificación del cliente en la central de riesgos de la SBS. */
final class FactorClasificacionSbs implements FactorScore {
    @Override
    public FactorEvaluado evaluar(
            DatosScore datos,
            ConfiguracionFactoresScore configuracion
    ) {
        var clasificacion = datos.central().clasificacion();
        return new FactorEvaluado("clasificacion_sbs", clasificacion == null ? "sin historial" : clasificacion.name(),
                redondear(configuracion.puntajesSbs().puntaje(clasificacion)), configuracion.ponderaciones().clasificacion());
    }
}
