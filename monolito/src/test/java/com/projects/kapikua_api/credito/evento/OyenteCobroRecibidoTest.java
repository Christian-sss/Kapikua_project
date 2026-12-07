package com.projects.kapikua_api.credito.evento;

import com.projects.kapikua_api.credito.service.CobranzaService;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.CobroRecibido;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageProperties;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Créditos registra la retención de cada CobroRecibido de billetera-service, una sola vez por evento (CU-06). */
class OyenteCobroRecibidoTest {
    static final UsuarioId NEGOCIO = new UsuarioId(20L);

    private final CobranzaService cobranza = mock(CobranzaService.class);
    private final ConsumoIdempotente consumo = mock(ConsumoIdempotente.class);
    private final Set<UUID> vistos = new HashSet<>();
    private OyenteCobroRecibido oyente;

    @BeforeEach
    void preparar() {
        when(consumo.procesar(any(UUID.class), any(Runnable.class))).thenAnswer(i -> {
            if (!vistos.add(i.getArgument(0))) return false;
            i.<Runnable>getArgument(1).run();
            return true;
        });
        oyente = new OyenteCobroRecibido(cobranza, consumo);
    }

    @Test
    void registraLaRetencionConLoQueBilleteraYaAparto() {
        oyente.alRecibirCobro(new CobroRecibido(NEGOCIO, 2L, 31L, Dinero.de("500"), Dinero.de("25")));
        verify(cobranza).aplicarRetencion(NEGOCIO, 31L, Dinero.de("500"), Dinero.de("25"));
    }

    @Test
    void elMismoEventoDosVecesSeProcesaUnaVez() {
        var evento = new CobroRecibido(NEGOCIO, 2L, 31L, Dinero.de("500"), Dinero.de("25"));
        oyente.alRecibirCobro(evento);
        oyente.alRecibirCobro(evento);
        verify(cobranza, times(1)).aplicarRetencion(any(), any(), any(), any());
    }

    @Test
    void elEventoLlegaPorJsonConLoApartado() {
        var conversor = PublicadorRabbit.conversorJson();
        var original = new CobroRecibido(NEGOCIO, 2L, 31L, Dinero.de("500"), Dinero.de("25"));
        var leido = (CobroRecibido) conversor.fromMessage(conversor.toMessage(original, new MessageProperties()));
        assertThat(leido).usingRecursiveComparison().ignoringFields("fecha").isEqualTo(original);
        assertThat(leido.fecha().isEqual(original.fecha())).isTrue();
    }

    @Test
    void unMensajeDesconocidoSeIgnora() {
        oyente.ignorar("otra cosa");
        verifyNoInteractions(cobranza);
    }
}
