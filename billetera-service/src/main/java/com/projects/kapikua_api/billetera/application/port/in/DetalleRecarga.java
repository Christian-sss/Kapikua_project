package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.shared.Dinero;

import java.time.OffsetDateTime;

public record DetalleRecarga(Long id, Dinero monto, String codigoPago, String estado, OffsetDateTime venceEn,
                             boolean porDevolver, OffsetDateTime fecha, OffsetDateTime fechaCierre,
                             Long transaccionId) {
    public boolean pendiente() {
        return "PENDIENTE".equals(estado);
    }

    public boolean confirmada() {
        return "CONFIRMADA".equals(estado);
    }
}
