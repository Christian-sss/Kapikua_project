package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cola durable de cumplimiento en el exchange {@code kapikua.eventos}: operaciones y diferencias de conciliación. */
@Configuration
class RabbitCumplimientoConfig {
    static final String COLA = "cumplimiento.eventos";

    @Bean
    TopicExchange exchangeEventos() {
        return new TopicExchange(PublicadorRabbit.EXCHANGE, true, false);
    }

    @Bean
    Queue colaCumplimiento() {
        return QueueBuilder.durable(COLA).build();
    }

    @Bean
    Binding operacionesRegistradas(Queue colaCumplimiento, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaCumplimiento).to(exchangeEventos).with("TransaccionRegistrada");
    }

    @Bean
    Binding diferenciasDeConciliacion(Queue colaCumplimiento, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaCumplimiento).to(exchangeEventos).with("DiferenciaConciliacion");
    }

    @Bean
    MessageConverter conversorJson() {
        return PublicadorRabbit.conversorJson();
    }
}
