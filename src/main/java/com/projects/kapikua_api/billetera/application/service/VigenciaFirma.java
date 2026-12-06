package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.out.ParametrosCanales;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

/** RNF-20: una notificación firmada solo vale si su sello de tiempo está dentro de los minutos permitidos. */
@Component
class VigenciaFirma {
    private final ParametrosCanales parametros;
    private final Clock clock;

    VigenciaFirma(ParametrosCanales parametros, Clock clock) {
        this.parametros = parametros;
        this.clock = clock;
    }

    Result<Void, ErrorBilletera> verificar(Instant firmadoEn) {
        var ahora = clock.instant();
        return parametros.minutosFirma(LocalDate.now(clock)).flatMap(minutos ->
                Duration.between(firmadoEn, ahora).abs().compareTo(Duration.ofMinutes(minutos)) > 0
                        ? Result.err(new ErrorBilletera.NotificacionInvalida("sello de tiempo vencido"))
                        : Result.ok());
    }
}
