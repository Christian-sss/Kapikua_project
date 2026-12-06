package com.projects.kapikua_api.credito.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class VigenciaTest {
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final ZoneOffset UTC_5 = ZoneOffset.ofHours(-5);

    @Test
    void cuentaLosDiasDesdeLaFechaLocalDeEmision() {
        // 23:30 en Lima del 9-nov ya es 10-nov en UTC: la vigencia se cuenta desde el día en Lima
        var emision = OffsetDateTime.of(2026, 11, 10, 4, 30, 0, 0, ZoneOffset.UTC);
        var v = Vigencia.desde(emision, LIMA, 7);
        assertThat(v.hasta()).isEqualTo(LocalDate.of(2026, 11, 16));
        assertThat(v.emitidaEn()).isEqualTo(emision);
    }

    @Test
    void sigueVigenteHastaElUltimoInstanteDelDiaYVenceALaMedianoche() {
        var v = new Vigencia(OffsetDateTime.of(2026, 11, 9, 10, 0, 0, 0, UTC_5), LocalDate.of(2026, 11, 16));
        var medianoche = OffsetDateTime.of(2026, 11, 17, 0, 0, 0, 0, UTC_5);

        assertThat(v.fin(LIMA)).isEqualTo(medianoche);
        assertThat(v.vigenteEn(medianoche.minusNanos(1), LIMA)).isTrue();
        assertThat(v.vigenteEn(medianoche, LIMA)).isFalse();
    }
}
