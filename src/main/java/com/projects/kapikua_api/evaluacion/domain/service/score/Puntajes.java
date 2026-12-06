package com.projects.kapikua_api.evaluacion.domain.service.score;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Cálculos comunes a los factores: porcentajes, límite de 0 a 100 y redondeo del puntaje.
 */
final class Puntajes {
    static final BigDecimal CIEN = BigDecimal.valueOf(100);

    private Puntajes() {
    }

    static BigDecimal porcentaje(BigDecimal parte, BigDecimal total) {
        return parte.multiply(CIEN).divide(total, 10, RoundingMode.HALF_EVEN);
    }

    static BigDecimal acotar(BigDecimal puntaje) {
        return puntaje.max(BigDecimal.ZERO).min(CIEN);
    }

    static BigDecimal redondear(BigDecimal puntaje) {
        return puntaje.setScale(2, RoundingMode.HALF_EVEN);
    }
}
