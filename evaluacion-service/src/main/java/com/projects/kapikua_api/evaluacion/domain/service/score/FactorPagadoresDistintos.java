package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;

import java.math.BigDecimal;

import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.acotar;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.porcentaje;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.redondear;

/** Cuántos clientes distintos le pagan, frente a la referencia configurada. */
final class FactorPagadoresDistintos implements FactorScore {
    @Override
    public FactorEvaluado evaluar(DatosScore datos, ConfiguracionFactoresScore configuracion) {
        var c = datos.cobros();
        var puntaje = acotar(porcentaje(BigDecimal.valueOf(c.pagadoresDistintos()),
                BigDecimal.valueOf(configuracion.referencias().refPagadores())));
        return new FactorEvaluado("pagadores_distintos", String.valueOf(c.pagadoresDistintos()),
                redondear(puntaje), configuracion.ponderaciones().pagadores());
    }
}
