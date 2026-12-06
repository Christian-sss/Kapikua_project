package com.projects.kapikua_api.credito.dto;

import com.projects.kapikua_api.shared.Dinero;

import java.time.OffsetDateTime;

/**
 * Un préstamo que el usuario respalda como aval, o que ya se pagó pero cuyo deudor aún le debe lo que el aval pagó
 * ({@code pagado} y {@code reembolsado}, RN-33).
 */
public record Garantia(Long prestamoId, String deudor, String estadoAval, String estadoPrestamo, Dinero monto,
                       int cuotasVencidas, Dinero vencido, OffsetDateTime avisadoEl, Dinero pagado,
                       Dinero reembolsado) {
    public boolean pagoCuotas() {
        return !pagado.esCero();
    }
}
