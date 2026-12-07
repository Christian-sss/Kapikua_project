package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Retención para la cuota que créditos configuró al desembolsar (CU-06): en cada cobro de esta billetera se aparta
 * {@code porcentaje} % del monto, en la misma transacción del cobro.
 */
public record RetencionActiva(Long billeteraId, int porcentaje, Long prestamoId) {
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    public RetencionActiva {
        if (porcentaje <= 0 || porcentaje > 100) throw new IllegalArgumentException("Porcentaje de retención inválido");
    }

    /** El porcentaje aplicado a un cobro, redondeado como lo hace créditos (2 decimales, HALF_EVEN). */
    public Dinero sobre(Dinero cobro) {
        return Dinero.de(cobro.valor().multiply(BigDecimal.valueOf(porcentaje)).divide(CIEN, 2, RoundingMode.HALF_EVEN));
    }
}
