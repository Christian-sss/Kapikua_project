package com.projects.kapikua_api.billetera.application.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class EsperaReintentosTest {
    @Test
    void laEsperaSeDuplicaHastaQuinceMinutos() {
        assertThat(RetiroService.espera(1)).isEqualTo(Duration.ofSeconds(5));
        assertThat(RetiroService.espera(2)).isEqualTo(Duration.ofSeconds(10));
        assertThat(RetiroService.espera(4)).isEqualTo(Duration.ofSeconds(40));
        assertThat(RetiroService.espera(8)).isEqualTo(Duration.ofSeconds(640));
        assertThat(RetiroService.espera(9)).as("1 280 s supera el tope").isEqualTo(Duration.ofMinutes(15));
        assertThat(RetiroService.espera(50)).isEqualTo(Duration.ofMinutes(15));
    }
}
