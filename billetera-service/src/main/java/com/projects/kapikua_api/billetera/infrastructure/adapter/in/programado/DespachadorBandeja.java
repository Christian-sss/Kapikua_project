package com.projects.kapikua_api.billetera.infrastructure.adapter.in.programado;

import com.projects.kapikua_api.billetera.application.port.in.DespacharOrdenesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** ADR-03: cada 5 segundos envía al banco las órdenes de retiro pendientes de la bandeja de salida. */
@Component
@ConditionalOnProperty(name = "kapikua.despachador.habilitado", havingValue = "true", matchIfMissing = true)
class DespachadorBandeja {
    private static final Logger log = LoggerFactory.getLogger(DespachadorBandeja.class);

    private final DespacharOrdenesUseCase despachar;

    DespachadorBandeja(DespacharOrdenesUseCase despachar) {
        this.despachar = despachar;
    }

    @Scheduled(fixedDelayString = "${kapikua.despachador.intervalo-ms:5000}")
    void enviarPendientes() {
        try {
            var enviadas = despachar.despachar();
            if (enviadas > 0) log.debug("Despachador: {} orden(es) enviadas", enviadas);
        } catch (RuntimeException e) {
            log.error("Falló una vuelta del despachador de la bandeja de salida", e);
        }
    }
}
