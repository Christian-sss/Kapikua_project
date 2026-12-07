package com.projects.kapikua_api.evaluacion.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cola durable de evaluación en el exchange {@code kapikua.eventos}: {@code UsuarioRegistrado} y los eventos de crédito
 * que mueven el historial (desembolso, atraso, pago y reembolso al aval).
 */
@Configuration
class RabbitEvaluacionConfig {
    static final String COLA = "evaluacion.eventos";

    @Bean
    TopicExchange exchangeEventos() {
        return new TopicExchange(PublicadorRabbit.EXCHANGE, true, false);
    }

    @Bean
    Queue colaEvaluacion() {
        return QueueBuilder.durable(COLA).build();
    }

    @Bean
    Binding usuarioRegistrado(Queue colaEvaluacion, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaEvaluacion).to(exchangeEventos).with("UsuarioRegistrado");
    }

    @Bean
    Binding prestamoDesembolsado(Queue colaEvaluacion, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaEvaluacion).to(exchangeEventos).with("PrestamoDesembolsado");
    }

    @Bean
    Binding atrasoDetectado(Queue colaEvaluacion, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaEvaluacion).to(exchangeEventos).with("AtrasoDetectado");
    }

    @Bean
    Binding prestamoPagado(Queue colaEvaluacion, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaEvaluacion).to(exchangeEventos).with("PrestamoPagado");
    }

    @Bean
    Binding avalReembolsado(Queue colaEvaluacion, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(colaEvaluacion).to(exchangeEventos).with("AvalReembolsado");
    }

    @Bean
    MessageConverter conversorJson() {
        return PublicadorRabbit.conversorJson();
    }
}
