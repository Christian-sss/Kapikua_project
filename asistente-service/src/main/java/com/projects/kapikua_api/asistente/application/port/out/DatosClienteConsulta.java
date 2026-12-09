package com.projects.kapikua_api.asistente.application.port.out;

import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.DatosCuenta;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

/**
 * Consultas de solo lectura a los servicios dueños del dato, con el token del asistente (solo GET en su lista blanca).
 * {@code usuarioId} sale siempre del JWT validado: el modelo nunca lo elige (ADR-22, criterio 6).
 */
public interface DatosClienteConsulta {
    Result<DatosCuenta.Billetera, ErrorAsistente> billetera(UsuarioId usuarioId);

    /** Vacío si el cliente no tiene un préstamo activo. */
    Result<Optional<DatosCuenta.Prestamo>, ErrorAsistente> prestamo(UsuarioId usuarioId);

    Result<DatosCuenta.Nivel, ErrorAsistente> nivel(UsuarioId usuarioId);
}
