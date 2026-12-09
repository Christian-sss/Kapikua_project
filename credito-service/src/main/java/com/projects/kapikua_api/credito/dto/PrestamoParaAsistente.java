package com.projects.kapikua_api.credito.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * ADR-22: lo que asistente-service puede leer del préstamo activo del cliente. Solo cifras y cuotas: sin el nombre del
 * aval, el código de la entidad ni la constancia de aceptación, que no necesita para responder. Las cuotas anuladas no
 * se incluyen.
 */
public record PrestamoParaAsistente(Long id, String estado, BigDecimal monto, BigDecimal tea, BigDecimal tcea,
                                    BigDecimal capitalPendiente, BigDecimal apartado, int cuotasVencidas,
                                    BigDecimal vencido, List<Cuota> cuotas) {
    public record Cuota(int numero, LocalDate vencimiento, BigDecimal total, BigDecimal pagado, BigDecimal pendiente,
                        String estado) {}
}
