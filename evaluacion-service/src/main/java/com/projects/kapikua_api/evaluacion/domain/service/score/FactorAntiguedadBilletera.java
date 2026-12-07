package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;

import java.math.BigDecimal;

import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.acotar;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.porcentaje;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.redondear;

/**
 * Días que tiene la billetera, frente a la antigüedad de referencia configurada. En el nivel 0 se puntúa con 100,
 * porque el monto ya está acotado por el tope fijo (RN-15).
 */
final class FactorAntiguedadBilletera implements FactorScore {


    @Override
    public FactorEvaluado evaluar(
            DatosScore datos,
            ConfiguracionFactoresScore configuracion
    ) {
        var c = datos.cobros();

        var puntaje = datos.historial().getNivel() == 0 ? BigDecimal.valueOf(100) : acotar(
                porcentaje(BigDecimal.valueOf(c.diasAntiguedad()),
                BigDecimal.valueOf(configuracion.referencias().refAntiguedadDias()))
        );


        return new FactorEvaluado("antiguedad_billetera", c.diasAntiguedad() + " días",
                redondear(puntaje), configuracion.ponderaciones().antiguedad());
    }
}
