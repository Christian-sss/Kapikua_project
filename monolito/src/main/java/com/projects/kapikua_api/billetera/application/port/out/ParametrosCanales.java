package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;

import java.time.LocalDate;

/** Parámetros vigentes de la recarga y el retiro, leídos de Cumplimiento. */
public interface ParametrosCanales {
    /** RN-34: horas que dura el código de pago. */
    Result<Integer, ErrorBilletera> horasVigencia(LocalDate fecha);

    /** RNF-20: antigüedad máxima del sello de tiempo de una notificación firmada. */
    Result<Integer, ErrorBilletera> minutosFirma(LocalDate fecha);

    /** RN-37: horas que puede esperar un retiro la confirmación del banco antes de revertirse. */
    Result<Integer, ErrorBilletera> horasConfirmacionRetiro(LocalDate fecha);
}
