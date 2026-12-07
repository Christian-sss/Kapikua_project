package com.projects.kapikua_api.shared.evento;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EventosIntegracionTest {
    private final UsuarioId u = new UsuarioId(1L);

    @Test
    void cadaEventoTraeUnIdUnicoYUnaFecha() {
        var a = new UsuarioRegistrado(u, "999", "Bodega");
        var b = new UsuarioRegistrado(u, "999", "Bodega");

        assertThat(a.idEvento()).isNotNull().isNotEqualTo(b.idEvento());
        assertThat(a.fecha()).isNotNull();
    }

    @Test
    void todosLosEventosDeIntegracionImplementanLaInterfaz() {
        var ahora = OffsetDateTime.now();
        List<EventoIntegracion> eventos = List.of(
                new UsuarioRegistrado(u, "999", "Bodega"),
                new CobroRecibido(u, 1L, 2L, Dinero.de("10"), Dinero.de("1")),
                new TransaccionRegistrada(1L, "TRANSFERENCIA", Dinero.de("5"), 1L, 2L, ahora),
                new DiferenciaConciliacion(1L, "REF", "detalle", ahora),
                new OperacionExternaActualizada(1L),
                new EventosCredito.PrestamoDesembolsado(u, "EFA-1"),
                new EventosCredito.AtrasoDetectado(u, 1L, 3),
                new EventosCredito.PrestamoPagado(u, 1L, false),
                new EventosCredito.AvalReembolsado(u, 1L),
                new EventosCredito.PagoRegistrado(u, 1L, "EFA-1", Dinero.de("20")));

        assertThat(eventos).allSatisfy(e -> {
            assertThat(e.idEvento()).isNotNull();
            assertThat(e.fecha()).isNotNull();
        });
        assertThat(eventos.stream().map(EventoIntegracion::idEvento).distinct()).hasSize(eventos.size());
    }

    @Test
    void laFechaDeTransaccionYConciliacionSigueSiendoLaQueSeLesDio() {
        var fecha = OffsetDateTime.parse("2026-12-01T10:00:00-05:00");

        assertThat(new TransaccionRegistrada(1L, "X", Dinero.de("1"), 1L, null, fecha).fecha()).isEqualTo(fecha);
        assertThat(new DiferenciaConciliacion(1L, "R", "d", fecha).fecha()).isEqualTo(fecha);
    }
}
