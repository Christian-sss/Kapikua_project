package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;

import java.math.BigDecimal;

import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.CIEN;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.acotar;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.redondear;

/** Comportamiento de pago en créditos anteriores de Kapikua: se descuenta por cada día del mayor atraso. */
final class FactorHistorialKapikua implements FactorScore {
    @Override
    public FactorEvaluado evaluar(DatosScore datos, ConfiguracionFactoresScore configuracion) {
        var h = datos.historial();
        var referencias = configuracion.referencias();
        var ponderacion = configuracion.ponderaciones().historial();
        if (h.esNuevo()) {
            return new FactorEvaluado("historial_kapikua", "sin créditos previos",
                    redondear(referencias.historialNuevo()), ponderacion);
        }
        var puntaje = acotar(CIEN.subtract(referencias.historialMenosPorDia()
                .multiply(BigDecimal.valueOf(h.getMaxDiasAtraso()))));
        return new FactorEvaluado("historial_kapikua", h.getMaxDiasAtraso() + " días de mayor atraso",
                redondear(puntaje), ponderacion);
    }
}
