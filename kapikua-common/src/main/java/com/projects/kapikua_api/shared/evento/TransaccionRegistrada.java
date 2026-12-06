package com.projects.kapikua_api.shared.evento;

import com.projects.kapikua_api.shared.Dinero;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TransaccionRegistrada(Long transaccionId,
                                    String tipo,
                                    Dinero monto,
                                    Long billeteraOrigenId,
                                    Long billeteraDestinoId,
                                    OffsetDateTime fecha,
                                    UUID idEvento) implements EventoIntegracion {

    public TransaccionRegistrada(Long transaccionId, String tipo, Dinero monto, Long billeteraOrigenId,
                                 Long billeteraDestinoId, OffsetDateTime fecha) {
        this(transaccionId, tipo, monto, billeteraOrigenId, billeteraDestinoId, fecha, UUID.randomUUID());
    }
}
