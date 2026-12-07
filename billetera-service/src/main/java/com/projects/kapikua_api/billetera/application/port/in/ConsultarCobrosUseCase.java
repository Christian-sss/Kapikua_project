package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;

import java.time.LocalDate;
import java.util.Optional;

/** Cobros recibidos por el titular en un periodo (la usa Evaluación). */
public interface ConsultarCobrosUseCase {
    Optional<ResumenCobros> cobros(UsuarioId usuarioId, LocalDate fechaSolicitud, int semanasPeriodo);
}
