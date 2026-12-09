package com.projects.kapikua_api.asistente.infrastructure.adapter.in.programado;

import com.projects.kapikua_api.asistente.application.port.in.BorrarConversacionesUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Purga diaria de las conversaciones que pasaron el plazo de conservación (ADR-22, Ley 29733). */
@Component
class PurgaProgramada {
    private final BorrarConversacionesUseCase borrar;

    PurgaProgramada(BorrarConversacionesUseCase borrar) {
        this.borrar = borrar;
    }

    @Scheduled(cron = "${kapikua.asistente.purga.cron:0 0 3 * * *}", zone = "America/Lima")
    void purgar() {
        borrar.purgarVencidas();
    }
}
