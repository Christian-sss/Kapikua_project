package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.domain.model.RetencionActiva;

import java.time.OffsetDateTime;
import java.util.Optional;

/** Retenciones activas por billetera (tabla billetera.retencion_activa): a lo más una por billetera. */
public interface RetencionActivaRepositoryPort {
    Optional<RetencionActiva> deBilletera(Long billeteraId);

    /** Crea o reemplaza la retención de la billetera. */
    void configurar(RetencionActiva retencion, OffsetDateTime fecha);

    /** Quita la retención de la billetera si es la de ese préstamo; {@code false} si no había. */
    boolean desactivar(Long billeteraId, Long prestamoId);
}
