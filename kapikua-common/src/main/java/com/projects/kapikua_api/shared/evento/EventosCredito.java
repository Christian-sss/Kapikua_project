package com.projects.kapikua_api.shared.evento;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.UUID;

public final class EventosCredito {
    private EventosCredito() {}

    public record PrestamoDesembolsado(UsuarioId usuarioId, String codigoCredito,
                                       UUID idEvento, OffsetDateTime fecha) implements EventoIntegracion {
        public PrestamoDesembolsado(UsuarioId usuarioId, String codigoCredito) {
            this(usuarioId, codigoCredito, UUID.randomUUID(), OffsetDateTime.now());
        }
    }

    public record AtrasoDetectado(UsuarioId usuarioId, Long prestamoId, int dias,
                                  UUID idEvento, OffsetDateTime fecha) implements EventoIntegracion {
        public AtrasoDetectado(UsuarioId usuarioId, Long prestamoId, int dias) {
            this(usuarioId, prestamoId, dias, UUID.randomUUID(), OffsetDateTime.now());
        }
    }

    /** {@code pagadoPorAval}: el aval pagó cuotas y el deudor aún no le reembolsa todo (RN-32). */
    public record PrestamoPagado(UsuarioId usuarioId, Long prestamoId, boolean pagadoPorAval,
                                 UUID idEvento, OffsetDateTime fecha) implements EventoIntegracion {
        public PrestamoPagado(UsuarioId usuarioId, Long prestamoId, boolean pagadoPorAval) {
            this(usuarioId, prestamoId, pagadoPorAval, UUID.randomUUID(), OffsetDateTime.now());
        }
    }

    /** El deudor terminó de reembolsar a su aval lo que pagó por un préstamo ya pagado (RN-33). */
    public record AvalReembolsado(UsuarioId usuarioId, Long prestamoId,
                                  UUID idEvento, OffsetDateTime fecha) implements EventoIntegracion {
        public AvalReembolsado(UsuarioId usuarioId, Long prestamoId) {
            this(usuarioId, prestamoId, UUID.randomUUID(), OffsetDateTime.now());
        }
    }

    public record PagoRegistrado(UsuarioId usuarioId, Long prestamoId, String codigoCredito, Dinero monto,
                                 UUID idEvento, OffsetDateTime fecha) implements EventoIntegracion {
        public PagoRegistrado(UsuarioId usuarioId, Long prestamoId, String codigoCredito, Dinero monto) {
            this(usuarioId, prestamoId, codigoCredito, monto, UUID.randomUUID(), OffsetDateTime.now());
        }
    }
}
