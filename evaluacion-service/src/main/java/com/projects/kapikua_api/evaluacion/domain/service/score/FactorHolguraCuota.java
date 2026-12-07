package com.projects.kapikua_api.evaluacion.domain.service.score;

import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;
import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;

import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.CIEN;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.acotar;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.porcentaje;
import static com.projects.kapikua_api.evaluacion.domain.service.score.Puntajes.redondear;

/** Cuánto margen queda entre la cuota pedida y la cuota máxima que sus cobros permiten. */
final class FactorHolguraCuota implements FactorScore {
    @Override
    public FactorEvaluado evaluar(
            DatosScore datos,
            ConfiguracionFactoresScore configuracion
    ) {

        var cuotaPedida = datos.cuotaPedida();
        var cuotaMaxima = datos.cuotaMaxima();
        var puntaje = cuotaMaxima.signum() == 0 ? BigDecimal.ZERO
                : acotar(CIEN.subtract(porcentaje(cuotaPedida.valor(), cuotaMaxima)));
        return new FactorEvaluado("holgura_cuota", cuotaPedida + " de " + Dinero.de(cuotaMaxima) + " posibles",
                redondear(puntaje), configuracion.ponderaciones().holgura());
    }
}
