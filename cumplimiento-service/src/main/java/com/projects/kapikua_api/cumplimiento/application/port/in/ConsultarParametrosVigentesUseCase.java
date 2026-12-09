package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/** Parámetros regulatorios vigentes (UIT, topes SBS, tasas, ventanas de alerta) a una fecha. */
public interface ConsultarParametrosVigentesUseCase {
    /** {@code codigo -> valor} de todos los parámetros vigentes en la fecha. */
    Map<String, BigDecimal> vigentes(LocalDate fecha);

    /** Tope por operación: UIT × TOPE_OPERACION_UIT. Sin parámetros vigentes no se puede operar. */
    Dinero topePorOperacion(LocalDate fecha);

    /** RN-38: porcentaje de lo recargado que, retirado dentro de la ventana, genera alerta. */
    BigDecimal porcentajeAlertaRetiro(LocalDate fecha);

    /** RN-38: ventana, en horas, entre la recarga y el retiro. */
    int horasAlertaRetiro(LocalDate fecha);
}
