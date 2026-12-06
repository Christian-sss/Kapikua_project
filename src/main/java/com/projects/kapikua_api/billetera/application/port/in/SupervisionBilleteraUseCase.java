package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Datos de una billetera que Cumplimiento necesita para revisar alertas y reclamos. */
public interface SupervisionBilleteraUseCase {
    List<OperacionTitular> operacionesDelTitular(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta);

    Optional<UsuarioId> titularDe(Long billeteraId);

    boolean bloqueada(Long billeteraId);

    Optional<Comprobante> comprobante(UsuarioId usuarioId, Long transaccionId);

    /** RN-38: lo recargado y lo retirado (confirmado) en el período. */
    record RecargasYRetiros(Dinero recargado, Dinero retirado) {}

    RecargasYRetiros recargasYRetiros(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta);
}
