package com.projects.kapikua_api.shared.mensajeria;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConsumoIdempotenteTest {
    private final RegistroEventosProcesados registro = mock(RegistroEventosProcesados.class);
    private final ConsumoIdempotente consumo =
            new ConsumoIdempotente(registro, TransactionOperations.withoutTransaction());

    @Test
    void procesaUnEventoNuevoUnaSolaVez() {
        var id = UUID.randomUUID();
        when(registro.marcar(id)).thenReturn(true);
        var ejecuciones = new AtomicInteger();

        assertThat(consumo.procesar(id, ejecuciones::incrementAndGet)).isTrue();
        assertThat(ejecuciones).hasValue(1);
    }

    @Test
    void ignoraUnEventoYaProcesado() {
        var id = UUID.randomUUID();
        when(registro.marcar(id)).thenReturn(false);
        var ejecuciones = new AtomicInteger();

        assertThat(consumo.procesar(id, ejecuciones::incrementAndGet)).isFalse();
        assertThat(ejecuciones).hasValue(0);
    }

    @Test
    void siLaAccionFallaElErrorSubeParaQueLaTransaccionDeshagaLaMarca() {
        var id = UUID.randomUUID();
        when(registro.marcar(id)).thenReturn(true);

        assertThatThrownBy(() -> consumo.procesar(id, () -> { throw new IllegalStateException("falla"); }))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void elRegistroInsertaConOnConflictDoNothingYSoloEsNuevoSiInsertoUnaFila() {
        var jdbc = mock(JdbcClient.class, RETURNS_DEEP_STUBS);
        var id = UUID.randomUUID();
        when(jdbc.sql(anyString()).param("id", id).update()).thenReturn(1, 0);
        var real = new RegistroEventosProcesados(jdbc);

        assertThat(real.marcar(id)).isTrue();
        assertThat(real.marcar(id)).isFalse();
        verify(jdbc, org.mockito.Mockito.atLeastOnce()).sql(org.mockito.ArgumentMatchers.contains("ON CONFLICT (id_evento) DO NOTHING"));
    }
}
