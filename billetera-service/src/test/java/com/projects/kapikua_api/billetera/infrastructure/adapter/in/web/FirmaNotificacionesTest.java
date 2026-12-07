package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FirmaNotificacionesTest {
    final FirmaNotificaciones firma = new FirmaNotificaciones(
            new FirmaNotificaciones.Secretos(Map.of("red-recaudacion", "secreto")));

    @Test
    void aceptaSoloLaFirmaDelMismoCuerpoYSello() {
        var cuerpo = "{\"monto\":50.00}";
        var f = firma.firmar("red-recaudacion", 100L, cuerpo).orElseThrow();
        assertThat(f).hasSize(64);
        assertThat(firma.esValida("red-recaudacion", 100L, cuerpo, f)).isTrue();
        assertThat(firma.esValida("red-recaudacion", 100L, cuerpo, f.toUpperCase())).isTrue();
        assertThat(firma.esValida("red-recaudacion", 101L, cuerpo, f)).isFalse();
        assertThat(firma.esValida("red-recaudacion", 100L, "{\"monto\":5000.00}", f)).isFalse();
        assertThat(firma.esValida("red-recaudacion", 100L, cuerpo, null)).isFalse();
    }

    @Test
    void unProveedorSinSecretoNoSePuedeFirmarNiValidar() {
        assertThat(firma.conoce("banco")).isFalse();
        assertThat(firma.firmar("banco", 1L, "x")).isEmpty();
        assertThat(firma.esValida("banco", 1L, "x", "00")).isFalse();
    }
}
