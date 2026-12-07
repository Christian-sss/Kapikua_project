package com.projects.kapikua_api.administracion;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** CU-19: pide a billetera ({@code POST /internal/conciliacion/ejecutar}) adelantar la conciliación de un día. */
@Component
class ConciliacionBilletera {
    /** Mismo contenido que el resumen de billetera: revisadas, con diferencia y pendientes. */
    record ResumenConciliacion(LocalDate dia, int revisadas, int diferencias, int pendientes) {}

    private final ClienteInterno billetera;

    ConciliacionBilletera(@Qualifier("billeteraLento") ClienteInterno billetera) {
        this.billetera = billetera;
    }

    ResumenConciliacion conciliar(LocalDate dia) {
        return switch (billetera.post("/internal/conciliacion/ejecutar?dia={dia}", null, ResumenConciliacion.class, dia.toString())) {
            case Result.Ok<ResumenConciliacion, ErrorInterno> ok -> ok.valor();
            case Result.Err<ResumenConciliacion, ErrorInterno> err -> throw new IllegalStateException(
                    "No se pudo ejecutar la conciliación: " + err.error().mensaje() + " " + err.error().detalle());
        };
    }
}
