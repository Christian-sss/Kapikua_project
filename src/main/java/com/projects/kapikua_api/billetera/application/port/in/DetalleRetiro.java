package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.shared.Dinero;

import java.time.OffsetDateTime;

public record DetalleRetiro(Long id, Dinero monto, String cciEnmascarado, String estado, String motivo,
                            OffsetDateTime fecha, OffsetDateTime fechaCierre, Long transaccionId) {
    public boolean enCurso() {
        return "SOLICITADO".equals(estado) || "EN_PROCESO".equals(estado);
    }
}
