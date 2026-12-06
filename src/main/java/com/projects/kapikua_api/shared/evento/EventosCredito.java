package com.projects.kapikua_api.shared.evento;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

public final class EventosCredito {
    private EventosCredito() {}

    public record PrestamoDesembolsado(UsuarioId usuarioId, String codigoCredito) {}

    public record AtrasoDetectado(UsuarioId usuarioId, Long prestamoId, int dias) {}

    /** {@code pagadoPorAval}: el aval pagó cuotas y el deudor aún no le reembolsa todo (RN-32). */
    public record PrestamoPagado(UsuarioId usuarioId, Long prestamoId, boolean pagadoPorAval) {}

    /** El deudor terminó de reembolsar a su aval lo que pagó por un préstamo ya pagado (RN-33). */
    public record AvalReembolsado(UsuarioId usuarioId, Long prestamoId) {}

    public record PagoRegistrado(UsuarioId usuarioId, Long prestamoId, String codigoCredito,
                                 Dinero monto) {}
}
