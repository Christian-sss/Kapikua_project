package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.Topes;
import com.projects.kapikua_api.shared.Result;

import java.time.LocalDate;

/** Topes SBS vigentes (por operación, saldo máximo y pagos del mes) a una fecha. */
public interface ParametrosTopes {
    Result<Topes, ErrorBilletera> topesVigentes(LocalDate fecha);
}
