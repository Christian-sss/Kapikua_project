package com.projects.kapikua_api.evaluacion.domain.model;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.MatematicaFinanciera;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

public record CondicionesSugeridas(
        Dinero monto,
        int cuotas,
        BigDecimal tea,
        Dinero cuota,
        int porcentajeRetencion
) {
    private static final CondicionesSugeridas NINGUNA = new CondicionesSugeridas(Dinero.CERO, 0, BigDecimal.ZERO,
            Dinero.CERO, 0);

    public CondicionesSugeridas {
        Objects.requireNonNull(monto);
        Objects.requireNonNull(cuota);
        tea = tea.setScale(2, RoundingMode.HALF_EVEN);
    }

    public static CondicionesSugeridas ninguna() {
        return NINGUNA;
    }

    public boolean hayOferta() {
        return cuotas > 0;
    }

    /**
     * Las mismas condiciones con otro monto: igual número de cuotas, TEA y retención, con la cuota recalculada
     * por sistema francés. Así se obtiene la oferta con aval a partir de la oferta sin aval.
     */
    public CondicionesSugeridas conMonto(Dinero otroMonto) {
        if (!hayOferta()) throw new IllegalStateException("Sin oferta no hay condiciones que recalcular");
        var nuevaCuota = MatematicaFinanciera.cuota(otroMonto, MatematicaFinanciera.tasaSemanal(tea), cuotas);
        return new CondicionesSugeridas(otroMonto, cuotas, tea, nuevaCuota, porcentajeRetencion);
    }
}
