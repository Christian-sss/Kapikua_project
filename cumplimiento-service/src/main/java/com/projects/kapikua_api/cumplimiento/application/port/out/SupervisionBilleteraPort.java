package com.projects.kapikua_api.cumplimiento.application.port.out;

import com.projects.kapikua_api.cumplimiento.domain.model.OperacionObservada;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Lo que Cumplimiento necesita de Billetera para vigilar y actuar sobre una billetera, en su propio lenguaje. */
public interface SupervisionBilleteraPort {
    List<OperacionObservada> operaciones(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta);

    Optional<UsuarioId> titular(Long billeteraId);

    boolean billeteraBloqueada(Long billeteraId);

    /** Pide bloquear la billetera. Vacío si se bloqueó; si no, el motivo por el que no se pudo. */
    Optional<String> bloquear(Long billeteraId, String motivo);

    boolean operacionDelUsuario(UsuarioId usuarioId, Long transaccionId);

    /** RN-38: lo recargado y lo retirado por la billetera en el período. */
    RecargasYRetiros recargasYRetiros(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta);

    record RecargasYRetiros(Dinero recargado, Dinero retirado) {}
}
