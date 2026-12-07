package com.projects.kapikua_api.credito.programado;

import com.projects.kapikua_api.credito.service.SagaDesembolso;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Saga del desembolso (CU-10), paso 4: cada minuto reintenta el abono de los préstamos PENDIENTE_DESEMBOLSO, con la
 * misma referencia {@code DES-{codigoCredito}}, así billetera abona una sola vez aunque el intento anterior sí llegara.
 */
@Component
class ReintentoDesembolsos {
    private final SagaDesembolso saga;

    ReintentoDesembolsos(SagaDesembolso saga) {
        this.saga = saga;
    }

    @Scheduled(fixedDelayString = "${kapikua.desembolso.reintento-ms:60000}",
            initialDelayString = "${kapikua.desembolso.reintento-ms:60000}")
    void reintentar() {
        saga.reintentarPendientes();
    }
}
