package com.projects.kapikua_api.cumplimiento.evento;

import com.projects.kapikua_api.cumplimiento.service.AlertaService;
import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class OyenteOperaciones {
    private static final Logger log = LoggerFactory.getLogger(OyenteOperaciones.class);

    private final AlertaService alertas;

    OyenteOperaciones(AlertaService alertas) {
        this.alertas = alertas;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void alRegistrarOperacion(TransaccionRegistrada operacion) {
        try {
            var nuevas = alertas.evaluar(operacion);
            if (nuevas > 0) log.info("Operación {}: {} alerta(s) de operación inusual", operacion.transaccionId(), nuevas);
        } catch (RuntimeException e) {
            log.error("No se pudieron evaluar las reglas de alerta de la operación {}", operacion.transaccionId(), e);
        }
    }

    /** CU-19: fallbackExecution porque la conciliación puede publicar fuera de una transacción. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void alEncontrarDiferencia(DiferenciaConciliacion diferencia) {
        try {
            if (alertas.registrarDiferencia(diferencia)) log.info("Conciliación: alerta {}", diferencia.referencia());
        } catch (RuntimeException e) {
            log.error("No se pudo registrar la diferencia de conciliación {}", diferencia.referencia(), e);
        }
    }
}
