package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;

/** Alertas que nacen de un evento: una operación inusual (RN-28, RN-38) o una diferencia de conciliación (CU-19). */
public interface RegistrarAlertaUseCase {
    /** Evalúa las reglas sobre una operación recién registrada. Devuelve cuántas alertas nuevas generó. */
    int evaluar(TransaccionRegistrada operacion);

    /** Cada diferencia queda como alerta; la misma referencia no se registra dos veces ({@code false} si ya estaba). */
    boolean registrarDiferencia(DiferenciaConciliacion diferencia);
}
