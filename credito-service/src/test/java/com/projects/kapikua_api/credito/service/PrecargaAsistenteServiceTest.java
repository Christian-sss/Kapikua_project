package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.BorradoresAsistente;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-22: la simulación precarga monto y cuotas del borrador del asistente; nada más. */
class PrecargaAsistenteServiceTest {
    private static final UsuarioId ANA = new UsuarioId(10L);
    private final UUID id = UUID.randomUUID();
    private String accion = "SIMULAR_CREDITO";
    private final PrecargaAsistenteService servicio = new PrecargaAsistenteService((usuario, borrador) ->
            usuario.equals(ANA) && borrador.equals(id)
                    ? Optional.of(new BorradoresAsistente.Borrador(accion, new BigDecimal("2000.00"), 8)) : Optional.empty());

    @Test
    void precargaMontoYCuotas() {
        assertThat(servicio.simulacion(ANA, id.toString()))
                .contains(new PrecargaAsistenteService.Simulacion(new BigDecimal("2000.00"), 8));
    }

    @Test
    void otroClienteOtraAccionOUnIdInvalidoNoPrecargan() {
        assertThat(servicio.simulacion(new UsuarioId(11L), id.toString())).isEmpty();
        assertThat(servicio.simulacion(ANA, "no-es-un-id")).isEmpty();
        assertThat(servicio.simulacion(ANA, null)).isEmpty();
        accion = "PAGAR_CUOTA";
        assertThat(servicio.simulacion(ANA, id.toString())).isEmpty();
    }
}
