package com.projects.kapikua_api.credito.evento;

import com.projects.kapikua_api.credito.service.CobranzaService;
import com.projects.kapikua_api.shared.evento.CobroRecibido;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Registra la retención de cada cobro que publica billetera-service (CU-06). Billetera ya apartó el porcentaje en la
 * transacción del cobro; aquí se anota la retención (origen DEUDOR) y se ajusta lo apartado a lo que pide la cuota, o
 * se aplica el reembolso o la retención del aval. Cada evento se procesa una sola vez (tabla evento_procesado); si
 * falla, la excepción deshace el registro del evento y RabbitMQ lo reentrega.
 */
@Component
@RabbitListener(queues = RabbitCreditoConfig.COLA)
class OyenteCobroRecibido {
    private static final Logger log = LoggerFactory.getLogger(OyenteCobroRecibido.class);

    private final CobranzaService cobranza;
    private final ConsumoIdempotente consumo;

    OyenteCobroRecibido(CobranzaService cobranza, ConsumoIdempotente consumo) {
        this.cobranza = cobranza;
        this.consumo = consumo;
    }

    @RabbitHandler
    void alRecibirCobro(CobroRecibido evento) {
        var procesado = consumo.procesar(evento.idEvento(), () ->
                cobranza.aplicarRetencion(evento.usuarioId(), evento.transaccionId(), evento.monto(), evento.apartado()));
        if (!procesado) log.debug("Evento {} ya procesado", evento.idEvento());
    }

    @RabbitHandler(isDefault = true)
    void ignorar(Object desconocido) {
        log.warn("Mensaje no esperado en la cola de créditos: {}", desconocido);
    }
}
