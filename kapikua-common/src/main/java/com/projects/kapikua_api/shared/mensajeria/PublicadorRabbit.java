package com.projects.kapikua_api.shared.mensajeria;

import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publica los eventos de integración en el exchange {@code kapikua.eventos} (topic) <b>después del commit</b>: si hay una
 * transacción activa, el envío espera a que confirme y se descarta si hace rollback; sin transacción, envía de
 * inmediato. La clave de enrutamiento es el nombre simple del evento (por ejemplo {@code UsuarioRegistrado}).
 */
public class PublicadorRabbit implements PublicadorEventos {
    public static final String EXCHANGE = "kapikua.eventos";
    public static final String PAQUETE_EVENTOS = "com.projects.kapikua_api.shared.evento";

    private final RabbitTemplate plantilla;

    public PublicadorRabbit(RabbitTemplate plantilla) {
        this.plantilla = plantilla;
    }

    /** Conversor JSON que los servicios registran en su RabbitTemplate y en sus listeners. */
    public static JacksonJsonMessageConverter conversorJson() {
        return new JacksonJsonMessageConverter(PAQUETE_EVENTOS);
    }

    public static String claveDe(Object evento) {
        return evento.getClass().getSimpleName();
    }

    @Override
    public void publicar(Object evento) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    enviar(evento);
                }
            });
        } else {
            enviar(evento);
        }
    }

    private void enviar(Object evento) {
        plantilla.convertAndSend(EXCHANGE, claveDe(evento), evento);
    }
}
