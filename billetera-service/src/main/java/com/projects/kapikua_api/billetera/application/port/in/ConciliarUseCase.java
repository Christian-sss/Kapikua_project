package com.projects.kapikua_api.billetera.application.port.in;

import java.time.LocalDate;

/** CU-19 – Conciliar operaciones externas (ADR-06). */
public interface ConciliarUseCase {
    /**
     * @param revisadas   recargas y retiros consultados al proveedor
     * @param diferencias diferencias registradas como alerta
     * @param pendientes  operaciones que siguen sin estado final (el proveedor no respondió o aún está en plazo)
     */
    record ResumenConciliacion(LocalDate dia, int revisadas, int diferencias, int pendientes) {}

    /** Concilia las operaciones de ese día y todas las que no tienen estado final. */
    ResumenConciliacion conciliar(LocalDate dia);
}
