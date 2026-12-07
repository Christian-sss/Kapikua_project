package com.projects.kapikua_api.credito.evento;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cola durable de créditos en el exchange {@code kapikua.eventos}: los cobros que billetera-service registra. */
@Configuration
class RabbitCreditoConfig {
    static final String COLA = "credito.eventos";

    @Bean
    Queue colaCredito() {
        return QueueBuilder.durable(COLA).build();
    }

    @Bean
    Binding cobrosRecibidos(Queue colaCredito, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaCredito).to(exchangeEventos).with("CobroRecibido");
    }
}
