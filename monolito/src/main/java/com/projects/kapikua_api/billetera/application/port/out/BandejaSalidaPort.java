package com.projects.kapikua_api.billetera.application.port.out;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Bandeja de salida de órdenes de retiro (ADR-03). */
public interface BandejaSalidaPort {
    record Orden(Long id, Long retiroId, int intentos) {}

    void encolar(Long retiroId, OffsetDateTime ahora);

    List<Long> listas(OffsetDateTime ahora, int limite);

    /** Toma la orden si sigue pendiente y nadie más la está enviando (bloqueo con SKIP LOCKED). */
    Optional<Orden> tomar(Long ordenId);

    void marcarEnviada(Long ordenId);

    void marcarFallida(Long ordenId, String error);

    void reprogramar(Long ordenId, int intentos, OffsetDateTime proximoIntento, String error);
}
