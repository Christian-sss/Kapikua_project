package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Exchange de eventos entre servicios y conversor JSON de sus mensajes. */
@Configuration
class RabbitConfig {
    @Bean
    TopicExchange exchangeEventos() {
        return new TopicExchange(PublicadorRabbit.EXCHANGE, true, false);
    }

    @Bean
    MessageConverter conversorJson() {
        return PublicadorRabbit.conversorJson();
    }
}
