package com.projects.kapikua_api.shared.mensajeria;

import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.EventosCredito;
import com.projects.kapikua_api.shared.evento.UsuarioRegistrado;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PublicadorRabbitTest {
    private final RabbitTemplate plantilla = mock(RabbitTemplate.class);
    private final PublicadorRabbit publicador = new PublicadorRabbit(plantilla);
    private final UsuarioRegistrado evento = new UsuarioRegistrado(new UsuarioId(1L), "999111222", "Bodega Ana");

    @AfterEach
    void cerrarSincronizacion() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void sinTransaccionPublicaDeInmediatoEnElExchangeDeEventos() {
        publicador.publicar(evento);

        verify(plantilla).convertAndSend("kapikua.eventos", "UsuarioRegistrado", (Object) evento);
    }

    @Test
    void conTransaccionEsperaAlCommit() {
        TransactionSynchronizationManager.initSynchronization();

        publicador.publicar(evento);
        verify(plantilla, never()).convertAndSend(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.<Object>any());

        List<TransactionSynchronization> sincronizaciones = TransactionSynchronizationManager.getSynchronizations();
        sincronizaciones.forEach(TransactionSynchronization::afterCommit);

        verify(plantilla).convertAndSend("kapikua.eventos", "UsuarioRegistrado", (Object) evento);
    }

    @Test
    void siLaTransaccionHaceRollbackNoPublicaNada() {
        TransactionSynchronizationManager.initSynchronization();

        publicador.publicar(evento);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(plantilla, never()).convertAndSend(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.<Object>any());
    }

    @Test
    void laClaveEsElNombreSimpleAunEnLosEventosAnidados() {
        assertThat(PublicadorRabbit.claveDe(new EventosCredito.PrestamoPagado(new UsuarioId(1L), 3L, false)))
                .isEqualTo("PrestamoPagado");
    }

    @Test
    void elConversorJsonConfiguradoSerializaYDeserializaLosEventos() {
        var conversor = PublicadorRabbit.conversorJson();
        var mensaje = conversor.toMessage(evento, new org.springframework.amqp.core.MessageProperties());

        var leido = conversor.fromMessage(mensaje);

        assertThat(leido).isInstanceOfSatisfying(UsuarioRegistrado.class, l -> {
            assertThat(l.idEvento()).isEqualTo(evento.idEvento());
            assertThat(l.usuarioId()).isEqualTo(evento.usuarioId());
            assertThat(l.nombreNegocio()).isEqualTo(evento.nombreNegocio());
            assertThat(l.fecha().toInstant()).isEqualTo(evento.fecha().toInstant());
        });
    }

    @Test
    void siRabbitNoRespondeLaFallaNoSubeAQuienPublicaPorqueLaOperacionYaQuedoConfirmada() {
        org.mockito.Mockito.doThrow(new org.springframework.amqp.AmqpConnectException(new java.io.IOException("sin broker")))
                .when(plantilla).convertAndSend(org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.<Object>any());

        publicador.publicar(evento);   // no lanza

        verify(plantilla).convertAndSend("kapikua.eventos", "UsuarioRegistrado", (Object) evento);
    }
}
