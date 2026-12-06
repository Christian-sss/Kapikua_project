package com.projects.kapikua_api.billetera.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.billetera.application.port.out.ParametrosCanales;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.cumplimiento.error.ParametroError;
import com.projects.kapikua_api.cumplimiento.service.ParametroService;
import com.projects.kapikua_api.shared.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Lee de Cumplimiento los parámetros vigentes de la recarga y el retiro. */
@Component
class ParametrosCanalesAdapter implements ParametrosCanales {
    private static final Logger log = LoggerFactory.getLogger(ParametrosCanalesAdapter.class);

    private final ParametroService parametros;

    ParametrosCanalesAdapter(ParametroService parametros) {
        this.parametros = parametros;
    }

    @Override
    public Result<Integer, ErrorBilletera> horasVigencia(LocalDate fecha) {
        return entero("RECARGA_HORAS_VIGENCIA", fecha);
    }

    @Override
    public Result<Integer, ErrorBilletera> minutosFirma(LocalDate fecha) {
        return entero("NOTIFICACION_MINUTOS_FIRMA", fecha);
    }

    @Override
    public Result<Integer, ErrorBilletera> horasConfirmacionRetiro(LocalDate fecha) {
        return entero("RETIRO_HORAS_CONFIRMACION", fecha);
    }

    private Result<Integer, ErrorBilletera> entero(String codigo, LocalDate fecha) {
        return switch (parametros.valorVigente(codigo, fecha)) {
            case Result.Ok<BigDecimal, ParametroError> ok -> Result.ok(ok.valor().intValue());
            case Result.Err<BigDecimal, ParametroError> err -> {
                log.error("Configuración incompleta: {}", err.error().mensaje());
                yield Result.err(new ErrorBilletera.ParametrosNoDisponibles());
            }
        };
    }
}
