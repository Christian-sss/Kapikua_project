package com.projects.kapikua_api.evaluacion.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.evaluacion.application.port.in.ActualizarHistorialUseCase;
import com.projects.kapikua_api.shared.evento.EventosCredito.AtrasoDetectado;
import com.projects.kapikua_api.shared.evento.EventosCredito.AvalReembolsado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PrestamoDesembolsado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PrestamoPagado;
import com.projects.kapikua_api.shared.evento.UsuarioRegistrado;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consume de RabbitMQ lo que publican identidad (usuario nuevo) y créditos (desembolso, atraso, pago, reembolso al aval)
 * para llevar el historial y el nivel. Cada evento se procesa una sola vez (tabla evento_procesado). Si la actualización
 * falla, la excepción sube y el mensaje se reintenta: no se debe perder un atraso ni un pago.
 */
@Component
@RabbitListener(queues = RabbitEvaluacionConfig.COLA)
class OyenteEventosCredito {
    private static final Logger log = LoggerFactory.getLogger(OyenteEventosCredito.class);

    private final ActualizarHistorialUseCase historial;
    private final ConsumoIdempotente consumo;

    OyenteEventosCredito(ActualizarHistorialUseCase historial, ConsumoIdempotente consumo) {
        this.historial = historial;
        this.consumo = consumo;
    }

    @RabbitHandler
    void alRegistrarseUnUsuario(UsuarioRegistrado e) {
        procesar(e.idEvento(), () -> historial.abrirHistorial(e.usuarioId()));
    }

    @RabbitHandler
    void alDesembolsar(PrestamoDesembolsado e) {
        procesar(e.idEvento(), () -> historial.registrarDesembolso(e.usuarioId()));
    }

    @RabbitHandler
    void alAtrasarse(AtrasoDetectado e) {
        procesar(e.idEvento(), () -> historial.registrarAtraso(e.usuarioId(), e.dias()));
    }

    @RabbitHandler
    void alPagarse(PrestamoPagado e) {
        procesar(e.idEvento(), () -> historial.registrarCreditoPagado(e.usuarioId(), e.pagadoPorAval()));
    }

    @RabbitHandler
    void alReembolsarAlAval(AvalReembolsado e) {
        procesar(e.idEvento(), () -> historial.registrarReembolsoAval(e.usuarioId()));
    }

    @RabbitHandler(isDefault = true)
    void ignorar(Object desconocido) {
        log.warn("Mensaje no esperado en la cola de evaluación: {}", desconocido);
    }

    private void procesar(java.util.UUID idEvento, Runnable accion) {
        if (!consumo.procesar(idEvento, accion)) log.debug("Evento {} ya procesado", idEvento);
    }
}
