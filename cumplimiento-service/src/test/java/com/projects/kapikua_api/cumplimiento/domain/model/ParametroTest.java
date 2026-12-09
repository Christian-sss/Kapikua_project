package com.projects.kapikua_api.cumplimiento.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-14: un parámetro rige desde una fecha (incluida) hasta otra (incluida), o sin fin. */
class ParametroTest {
    private static final LocalDate DESDE = LocalDate.of(2026, 11, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 12, 31);

    private static Parametro acotado() {
        return Parametro.reconstituir(7L, "UIT", new BigDecimal("5350.0000"), DESDE, HASTA, "DS de prueba");
    }

    private static Parametro sinFin() {
        return Parametro.reconstituir(8L, "TOPE_OPERACION_UIT", new BigDecimal("2.0000"), DESDE, null, "DS de prueba");
    }

    @Test
    void reconstituirConservaTodosLosDatos() {
        var p = acotado();
        assertThat(p.getId()).isEqualTo(7L);
        assertThat(p.getCodigo()).isEqualTo("UIT");
        assertThat(p.getValor()).isEqualByComparingTo("5350");
        assertThat(p.getVigenteDesde()).isEqualTo(DESDE);
        assertThat(p.getVigenteHasta()).isEqualTo(HASTA);
        assertThat(p.getFuente()).isEqualTo("DS de prueba");
    }

    @Test
    void rigeDesdeElPrimerDiaHastaElUltimoAmbosIncluidos() {
        var p = acotado();
        assertThat(p.estaVigente(DESDE.minusDays(1))).isFalse();
        assertThat(p.estaVigente(DESDE)).isTrue();
        assertThat(p.estaVigente(LocalDate.of(2026, 11, 20))).isTrue();
        assertThat(p.estaVigente(HASTA)).isTrue();
        assertThat(p.estaVigente(HASTA.plusDays(1))).isFalse();
    }

    @Test
    void sinFechaFinalSigueVigenteParaSiempreDespuesDeEmpezar() {
        var p = sinFin();
        assertThat(p.getVigenteHasta()).isNull();
        assertThat(p.estaVigente(DESDE.minusDays(1))).isFalse();
        assertThat(p.estaVigente(DESDE)).isTrue();
        assertThat(p.estaVigente(LocalDate.of(2099, 1, 1))).isTrue();
    }
}
