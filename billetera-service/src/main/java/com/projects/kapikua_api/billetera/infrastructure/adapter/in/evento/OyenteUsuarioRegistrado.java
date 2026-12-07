package com.projects.kapikua_api.billetera.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.billetera.application.port.in.AbrirBilleteraUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.evento.UsuarioRegistrado;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Abre la billetera ACTIVA cuando identidad-service publica {@code UsuarioRegistrado} por RabbitMQ. Cada evento se
 * procesa una sola vez (tabla evento_procesado). Si la apertura falla, la excepción deshace el registro del evento y
 * RabbitMQ lo reentrega (reintentos de {@code spring.rabbitmq.listener.simple.retry}).
 */
@Component
@RabbitListener(queues = RabbitBilleteraConfig.COLA)
class OyenteUsuarioRegistrado {
    private static final Logger log = LoggerFactory.getLogger(OyenteUsuarioRegistrado.class);

    private final AbrirBilleteraUseCase abrirBilletera;
    private final ConsumoIdempotente consumo;

    OyenteUsuarioRegistrado(AbrirBilleteraUseCase abrirBilletera, ConsumoIdempotente consumo) {
        this.abrirBilletera = abrirBilletera;
        this.consumo = consumo;
    }

    @RabbitHandler
    void alRegistrarse(UsuarioRegistrado evento) {
        var procesado = consumo.procesar(evento.idEvento(), () -> {
            var resultado = abrirBilletera.abrir(evento.usuarioId(), evento.celular(), evento.nombreNegocio());
            if (resultado instanceof Result.Err<Long, ErrorBilletera> err) {
                throw new IllegalStateException("No se pudo abrir la billetera: " + err.error().codigo());
            }
        });
        if (!procesado) log.debug("Evento {} ya procesado", evento.idEvento());
    }

    @RabbitHandler(isDefault = true)
    void ignorar(Object desconocido) {
        log.warn("Mensaje no esperado en la cola de billetera: {}", desconocido);
    }
}
