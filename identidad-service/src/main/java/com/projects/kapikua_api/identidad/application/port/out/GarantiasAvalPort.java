package com.projects.kapikua_api.identidad.application.port.out;

import com.projects.kapikua_api.shared.UsuarioId;

/**
 * Lo que Identidad pregunta a Créditos antes de revocar los consentimientos de un aval (RN-39). Lo contesta Créditos,
 * para que Identidad no dependa de él.
 */
public interface GarantiasAvalPort {
    /** El usuario respalda como aval un préstamo vigente o en mora. */
    boolean respaldaPrestamoVigente(UsuarioId usuarioId);
}
