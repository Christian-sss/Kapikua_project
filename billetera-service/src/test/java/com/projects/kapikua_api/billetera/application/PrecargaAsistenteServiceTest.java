package com.projects.kapikua_api.billetera.application;

import com.projects.kapikua_api.billetera.application.port.in.PrecargaAsistenteUseCase.Operacion;
import com.projects.kapikua_api.billetera.application.port.out.BorradoresAsistente;
import com.projects.kapikua_api.billetera.application.service.PrecargaAsistenteService;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-22: el borrador del asistente solo precarga el monto, y solo en la pantalla de su operación. */
class PrecargaAsistenteServiceTest {
    private static final UsuarioId ANA = new UsuarioId(10L);
    private final UUID id = UUID.randomUUID();
    private final List<UsuarioId> pedidos = new ArrayList<>();
    private Optional<BorradoresAsistente.Borrador> guardado = Optional.of(new BorradoresAsistente.Borrador("TRANSFERIR", new BigDecimal("50.00")));
    private final PrecargaAsistenteService servicio = new PrecargaAsistenteService((usuario, borrador) -> {
        pedidos.add(usuario);
        return borrador.equals(id) ? guardado : Optional.empty();
    });

    @Test
    void precargaElMontoDeSuOperacion() {
        assertThat(servicio.precarga(ANA, id.toString(), Operacion.TRANSFERIR)).map(p -> p.monto()).contains(new BigDecimal("50.00"));
        assertThat(pedidos).containsExactly(ANA);
    }

    @Test
    void unBorradorDeOtraOperacionNoSeUsa() {
        assertThat(servicio.precarga(ANA, id.toString(), Operacion.RETIRAR)).isEmpty();
        assertThat(servicio.precarga(ANA, id.toString(), Operacion.RECARGAR)).isEmpty();
    }

    @Test
    void sinBorradorOConUnIdinvalidoNoSePreguntaAlAsistente() {
        assertThat(servicio.precarga(ANA, null, Operacion.TRANSFERIR)).isEmpty();
        assertThat(servicio.precarga(ANA, " ", Operacion.TRANSFERIR)).isEmpty();
        assertThat(servicio.precarga(ANA, "../../internal/desembolsos", Operacion.TRANSFERIR)).isEmpty();
        assertThat(pedidos).isEmpty();
    }

    @Test
    void vencidoOAjenoEsComoSiNoHubiera() {
        guardado = Optional.empty();
        assertThat(servicio.precarga(ANA, id.toString(), Operacion.TRANSFERIR)).isEmpty();
        assertThat(servicio.precarga(ANA, UUID.randomUUID().toString(), Operacion.TRANSFERIR)).isEmpty();
    }
}
