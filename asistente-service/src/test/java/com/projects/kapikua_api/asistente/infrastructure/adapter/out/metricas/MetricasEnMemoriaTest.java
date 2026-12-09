package com.projects.kapikua_api.asistente.infrastructure.adapter.out.metricas;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MetricasEnMemoriaTest {
    @Test
    void cuentaMensajesRechazosYLatenciaSinContenido() {
        var m = new MetricasEnMemoria();
        m.mensajeRecibido();
        m.mensajeRecibido();
        m.llamadaAlModelo("ok", 100);
        m.llamadaAlModelo("ok", 300);
        m.llamadaAlModelo("tiempo_agotado", 20_000);
        m.rechazo("limite_diario");

        var datos = m.instantanea();
        assertThat(datos).containsEntry("mensajes", 2L).containsEntry("modelo.ok", 2L).containsEntry("modelo.tiempo_agotado", 1L)
                .containsEntry("modelo.total", 3L).containsEntry("modelo.ms_maximo", 20_000L)
                .containsEntry("modelo.ms_promedio", 6_800L).containsEntry("rechazo.limite_diario", 1L);
        m.volcar();
    }

    @Test
    void sinLlamadasElPromedioEsCero() {
        assertThat(new MetricasEnMemoria().instantanea()).containsEntry("modelo.ms_promedio", 0L).containsEntry("mensajes", 0L);
    }
}
