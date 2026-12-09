package com.projects.kapikua_api.cumplimiento.application.port.in;

import java.time.LocalDate;

/** CU-19: el Administrador adelanta la conciliación de un día sin esperar a la 1:00 a. m. */
public interface EjecutarConciliacionUseCase {
    /** Mismo contenido que el resumen de billetera: revisadas, con diferencia y pendientes. */
    record ResumenConciliacion(LocalDate dia, int revisadas, int diferencias, int pendientes) {}

    ResumenConciliacion conciliar(LocalDate dia);
}
