package com.projects.kapikua_api.credito.evento;

import com.projects.kapikua_api.credito.client.EntidadFinanciera;
import com.projects.kapikua_api.shared.evento.EventosCredito.PagoRegistrado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class OyentesCobranza {
    private static final Logger log = LoggerFactory.getLogger(OyentesCobranza.class);

    private final EntidadFinanciera entidad;

    OyentesCobranza(EntidadFinanciera entidad) {
        this.entidad = entidad;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void alRegistrarPago(PagoRegistrado e) {
        var r = entidad.registrarPago(e.codigoCredito(), e.monto());
        if (!r.esOk()) log.error("Conciliar: no se informó a la entidad aliada el pago de {} del crédito {}", e.monto(), e.codigoCredito());
    }
}
