package com.projects.kapikua_api.cumplimiento.application.service;

import com.projects.kapikua_api.cumplimiento.application.port.in.EjecutarConciliacionUseCase;
import com.projects.kapikua_api.cumplimiento.application.port.out.ConciliacionPort;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/** CU-19: el Administrador adelanta la conciliación de un día; billetera la ejecuta y devuelve el resumen. */
@Service
public class ConciliacionService implements EjecutarConciliacionUseCase {
    private final ConciliacionPort conciliacion;

    public ConciliacionService(ConciliacionPort conciliacion) {
        this.conciliacion = conciliacion;
    }

    @Override
    public ResumenConciliacion conciliar(LocalDate dia) {
        return conciliacion.conciliar(dia);
    }
}
