package com.projects.kapikua_api.billetera.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cola durable de billetera en el exchange {@code kapikua.eventos}: los usuarios que identidad registra. */
@Configuration
class RabbitBilleteraConfig {
    static final String COLA = "billetera.eventos";

    @Bean
    Queue colaBilletera() {
        return QueueBuilder.durable(COLA).build();
    }

    @Bean
    Binding usuariosRegistrados(Queue colaBilletera, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaBilletera).to(exchangeEventos).with("UsuarioRegistrado");
    }
}
