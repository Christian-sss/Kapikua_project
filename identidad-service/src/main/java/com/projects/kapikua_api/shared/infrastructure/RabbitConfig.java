package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Identidad publica {@code UsuarioRegistrado} en el exchange de eventos, después del commit del registro. */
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

    @Bean
    PublicadorEventos publicadorEventos(RabbitTemplate plantilla) {
        return new PublicadorRabbit(plantilla);
    }
}
