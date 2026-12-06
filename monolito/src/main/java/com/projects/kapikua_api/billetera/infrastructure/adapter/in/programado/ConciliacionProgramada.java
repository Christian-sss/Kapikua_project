package com.projects.kapikua_api.billetera.infrastructure.adapter.in.programado;

import com.projects.kapikua_api.billetera.application.port.in.ConciliarUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/** ADR-06: a la 1:00 a. m. (hora de Lima) concilia las recargas y los retiros del día anterior (CU-19). */
@Component
class ConciliacionProgramada {
    private static final Logger log = LoggerFactory.getLogger(ConciliacionProgramada.class);

    private final ConciliarUseCase conciliar;
    private final Clock clock;

    ConciliacionProgramada(ConciliarUseCase conciliar, Clock clock) {
        this.conciliar = conciliar;
        this.clock = clock;
    }

    @Scheduled(cron = "${kapikua.conciliacion.cron:0 0 1 * * *}", zone = "America/Lima")
    void conciliarAyer() {
        try {
            conciliar.conciliar(LocalDate.now(clock).minusDays(1));
        } catch (RuntimeException e) {
            log.error("Falló la conciliación diaria", e);
        }
    }
}
