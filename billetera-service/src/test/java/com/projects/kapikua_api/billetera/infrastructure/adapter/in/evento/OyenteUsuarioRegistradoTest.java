package com.projects.kapikua_api.billetera.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.billetera.application.port.in.AbrirBilleteraUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.UsuarioRegistrado;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Billetera abre la cuenta cuando identidad-service publica UsuarioRegistrado, una sola vez por evento. */
class OyenteUsuarioRegistradoTest {
    private final AbrirBilleteraUseCase abrir = mock(AbrirBilleteraUseCase.class);
    private final ConsumoIdempotente consumo = mock(ConsumoIdempotente.class);
    private final Set<UUID> vistos = new HashSet<>();
    private OyenteUsuarioRegistrado oyente;

    @BeforeEach
    void preparar() {
        // Igual que el real: el trabajo corre solo si el id del evento es nuevo.
        when(consumo.procesar(any(UUID.class), any(Runnable.class))).thenAnswer(i -> {
            if (!vistos.add(i.getArgument(0))) return false;
            i.<Runnable>getArgument(1).run();
            return true;
        });
        oyente = new OyenteUsuarioRegistrado(abrir, consumo);
    }

    @Test
    void alRegistrarseSeAbreLaBilleteraConElCelularYElNegocio() {
        var evento = new UsuarioRegistrado(new UsuarioId(5L), "987654321", "Bodega Ana");
        when(abrir.abrir(new UsuarioId(5L), "987654321", "Bodega Ana")).thenReturn(Result.ok(10L));

        oyente.alRegistrarse(evento);

        verify(abrir).abrir(new UsuarioId(5L), "987654321", "Bodega Ana");
    }

    @Test
    void elMismoEventoEntregadoDosVecesAbreUnaSolaBilletera() {
        var evento = new UsuarioRegistrado(new UsuarioId(5L), "987654321", null);
        when(abrir.abrir(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any())).thenReturn(Result.ok(10L));

        oyente.alRegistrarse(evento);
        oyente.alRegistrarse(evento);

        verify(abrir, times(1)).abrir(new UsuarioId(5L), "987654321", null);
    }

    @Test
    void siNoSePuedeAbrirLaExcepcionSubeParaQueRabbitReintente() {
        var evento = new UsuarioRegistrado(new UsuarioId(5L), "987654321", null);
        when(abrir.abrir(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
                .thenReturn(Result.err(new ErrorBilletera.BilleteraNoEncontrada()));

        assertThatThrownBy(() -> oyente.alRegistrarse(evento)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No se pudo abrir la billetera");
    }

    @Test
    void unMensajeDesconocidoSeIgnoraSinAbrirNada() {
        oyente.ignorar("algo raro");
        verify(abrir, never()).abrir(any(), any(), any());
        assertThat(vistos).isEmpty();
    }
}
