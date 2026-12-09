package com.projects.kapikua_api.cumplimiento.application.service;

import com.projects.kapikua_api.shared.parametros.ParametroError;
import com.projects.kapikua_api.cumplimiento.domain.model.Parametro;
import com.projects.kapikua_api.cumplimiento.application.port.in.ConsultarParametrosVigentesUseCase;
import com.projects.kapikua_api.cumplimiento.application.port.out.ParametroRepositoryPort;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.stream.Collectors;

/** Parámetros regulatorios vigentes (UIT, topes SBS, tasas). Los usan también Billetera, Evaluación y Crédito. */
@Service
public class ParametroService implements ConsultarParametrosVigentesUseCase {

    private final ParametroRepositoryPort parametros;

    public ParametroService(ParametroRepositoryPort parametros) {
        this.parametros = parametros;
    }

    public Result<BigDecimal, ParametroError> valorVigente(String codigo, LocalDate fecha) {
        return parametros.vigente(codigo, fecha)
                .map(Parametro::getValor)
                .<Result<BigDecimal, ParametroError>>map(Result::ok)
                .orElseGet(() -> Result.err(new ParametroError.NoVigente(codigo, fecha)));
    }

    @Override
    public Map<String, BigDecimal> vigentes(LocalDate fecha) {
        return parametros.vigentes(fecha).stream()
                .collect(Collectors.toUnmodifiableMap(Parametro::getCodigo, Parametro::getValor));
    }

    /** Tope por operación: UIT × TOPE_OPERACION_UIT. Sin parámetros vigentes no se puede operar. */
    @Override
    public Dinero topePorOperacion(LocalDate fecha) {
        return Dinero.de(valor("UIT", fecha).multiply(valor("TOPE_OPERACION_UIT", fecha)));
    }

    /** RN-38: porcentaje de lo recargado que, retirado dentro de la ventana, genera alerta. */
    @Override
    public BigDecimal porcentajeAlertaRetiro(LocalDate fecha) {
        return valor("ALERTA_RETIRO_PORC", fecha);
    }

    /** RN-38: ventana, en horas, entre la recarga y el retiro. */
    @Override
    public int horasAlertaRetiro(LocalDate fecha) {
        return valor("ALERTA_RETIRO_HORAS", fecha).intValue();
    }

    private BigDecimal valor(String codigo, LocalDate fecha) {
        return switch (valorVigente(codigo, fecha)) {
            case Result.Ok<BigDecimal, ParametroError> ok -> ok.valor();
            case Result.Err<BigDecimal, ParametroError> err -> throw new IllegalStateException(err.error().mensaje());
        };
    }
}
