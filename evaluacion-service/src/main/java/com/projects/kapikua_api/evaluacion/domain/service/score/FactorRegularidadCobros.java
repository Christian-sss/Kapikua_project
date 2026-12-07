package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;

import java.math.BigDecimal;

import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.porcentaje;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.redondear;

/** Porcentaje de semanas del periodo en las que el cliente recibió cobros. */
final class FactorRegularidadCobros implements FactorScore {
    @Override
    public FactorEvaluado evaluar(DatosScore datos, ConfiguracionFactoresScore configuracion) {
        var c = datos.cobros();
        var puntaje = c.semanas() == 0 ? BigDecimal.ZERO
                : porcentaje(BigDecimal.valueOf(c.semanasConCobros()), BigDecimal.valueOf(c.semanas()));
        return new FactorEvaluado("regularidad_cobros", c.semanasConCobros() + "/" + c.semanas() + " semanas",
                redondear(puntaje), configuracion.ponderaciones().regularidad());
    }
}
