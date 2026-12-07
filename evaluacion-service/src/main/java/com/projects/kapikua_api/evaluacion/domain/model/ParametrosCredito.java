package com.projects.kapikua_api.evaluacion.domain.model;

/**
 * Parámetros vigentes de la política de crédito. {@code usoMinimoArranque} es el uso mínimo del nivel 0
 * (14 días, 2 semanas con cobros y 8 cobros); {@code usoMinimo}, el de los niveles 1 en adelante (RN-08).
 */
public record ParametrosCredito(
        UsoMinimo usoMinimo,
        LimitesCredito limitesCredito,
        ReglasScore score,
        ReglasRetencion retencion,
        ReglasNivel reglasNivel,
        UsoMinimo usoMinimoArranque
) {
    public ParametrosCredito(UsoMinimo usoMinimo, LimitesCredito limitesCredito, ReglasScore score,
                             ReglasRetencion retencion, ReglasNivel reglasNivel) {
        this(usoMinimo, limitesCredito, score, retencion, reglasNivel, null);
    }

    public ParametrosCredito {
        if (reglasNivel.esArranque(0) && usoMinimoArranque == null) {
            throw new IllegalArgumentException("El nivel 0 necesita su propio uso mínimo");
        }
    }

    public UsoMinimo usoMinimoPara(int nivel) {
        return reglasNivel.esArranque(nivel) ? usoMinimoArranque : usoMinimo;
    }
}
