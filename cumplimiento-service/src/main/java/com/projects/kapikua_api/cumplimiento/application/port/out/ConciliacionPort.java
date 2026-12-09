package com.projects.kapikua_api.cumplimiento.application.port.out;

import com.projects.kapikua_api.cumplimiento.application.port.in.EjecutarConciliacionUseCase.ResumenConciliacion;

import java.time.LocalDate;

/** Pide a billetera que adelante la conciliación de un día (CU-19). Si no puede, falla con una excepción. */
public interface ConciliacionPort {
    ResumenConciliacion conciliar(LocalDate dia);
}
