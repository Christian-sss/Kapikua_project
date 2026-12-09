package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.cumplimiento.application.port.in.RegistrarAlertaUseCase;
import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consume de RabbitMQ lo que billetera publica. Cada evento se procesa una sola vez (tabla evento_procesado) y, como
 * antes, una falla se registra en el log y no detiene al siguiente mensaje.
 */
@Component
@RabbitListener(queues = RabbitCumplimientoConfig.COLA)
class OyenteOperaciones {
    private static final Logger log = LoggerFactory.getLogger(OyenteOperaciones.class);

    private final RegistrarAlertaUseCase alertas;
    private final ConsumoIdempotente consumo;

    OyenteOperaciones(RegistrarAlertaUseCase alertas, ConsumoIdempotente consumo) {
        this.alertas = alertas;
        this.consumo = consumo;
    }

    @RabbitHandler
    void alRegistrarOperacion(TransaccionRegistrada operacion) {
        try {
            var procesado = consumo.procesar(operacion.idEvento(), () -> {
                var nuevas = alertas.evaluar(operacion);
                if (nuevas > 0) log.info("Operación {}: {} alerta(s) de operación inusual", operacion.transaccionId(), nuevas);
            });
            if (!procesado) log.debug("Evento {} ya procesado", operacion.idEvento());
        } catch (RuntimeException e) {
            log.error("No se pudieron evaluar las reglas de alerta de la operación {}", operacion.transaccionId(), e);
        }
    }

    /** CU-19: la misma referencia no se registra dos veces, ni aunque el evento llegue repetido. */
    @RabbitHandler
    void alEncontrarDiferencia(DiferenciaConciliacion diferencia) {
        try {
            var procesado = consumo.procesar(diferencia.idEvento(), () -> {
                if (alertas.registrarDiferencia(diferencia)) log.info("Conciliación: alerta {}", diferencia.referencia());
            });
            if (!procesado) log.debug("Evento {} ya procesado", diferencia.idEvento());
        } catch (RuntimeException e) {
            log.error("No se pudo registrar la diferencia de conciliación {}", diferencia.referencia(), e);
        }
    }

    @RabbitHandler(isDefault = true)
    void ignorar(Object desconocido) {
        log.warn("Mensaje no esperado en la cola de cumplimiento: {}", desconocido);
    }
}
