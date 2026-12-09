package com.projects.kapikua_api.asistente.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Lo que los servicios dueños devuelven al asistente, ya traducido a su modelo. Nunca pasa por el modelo de lenguaje. */
public final class DatosCuenta {
    private DatosCuenta() {}

    public record Billetera(BigDecimal saldo, BigDecimal saldoApartado, BigDecimal saldoDisponible,
                            BigDecimal topePorOperacion, List<Movimiento> movimientos) {
        public Billetera {
            movimientos = movimientos == null ? List.of() : List.copyOf(movimientos);
        }
    }

    /** {@code descripcion} puede venir escrita por otra persona: se muestra como dato, nunca se envía al modelo. */
    public record Movimiento(String tipo, String descripcion, BigDecimal monto, OffsetDateTime fecha) {}

    public record Prestamo(String estado, BigDecimal capitalPendiente, int cuotasVencidas, BigDecimal vencido,
                           List<Cuota> cuotas) {
        public Prestamo {
            cuotas = cuotas == null ? List.of() : List.copyOf(cuotas);
        }

        /** La cuota con saldo pendiente que vence primero. */
        public Optional<Cuota> proximaPendiente() {
            return cuotas.stream().filter(c -> c.pendiente() != null && c.pendiente().signum() > 0)
                    .min(Comparator.comparing(Cuota::vencimiento));
        }
    }

    public record Cuota(int numero, LocalDate vencimiento, BigDecimal total, BigDecimal pendiente, String estado) {}

    public record Nivel(int nivel, int nivelMaximo, int cuotasMinimas, int maxCuotas, BigDecimal tea, boolean bloqueado) {}
}
