package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;

import java.time.Instant;

/** Respuesta firmada del banco a una orden de retiro (CU-18, pasos 9 y 9a). */
public interface NotificacionesBancoUseCase {
    enum Resultado { COMPLETADO, REVERTIDO, YA_PROCESADA }

    record InformeRetiro(String referencia, String referenciaBanco, boolean completado, String motivo) {}

    Result<Resultado, ErrorBilletera> retiroInformado(InformeRetiro informe, Instant firmadoEn);
}
