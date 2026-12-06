package com.projects.kapikua_api.evaluacion.domain.model;

import java.util.ArrayList;
import java.util.Optional;

/** Uso mínimo de la billetera para solicitar crédito (RN-08). */
public record UsoMinimo(int usoMinDias, int usoMinSemanasConCobro, int usoMinCobros, int periodoCobrosSemanas) {

    public boolean cumple(CobrosDelPeriodo c) {
        return faltante(c).isEmpty();
    }

    /** Lo que le falta a la billetera para cumplir el uso mínimo, en palabras del cliente; vacío si lo cumple. */
    public Optional<String> faltante(CobrosDelPeriodo c) {
        var faltas = new ArrayList<String>();
        if (c.diasAntiguedad() < usoMinDias) {
            faltas.add("tu billetera debe tener al menos " + usoMinDias + " días (tiene " + c.diasAntiguedad() + ")");
        }
        if (c.semanasConCobros() < usoMinSemanasConCobro) {
            faltas.add("necesitas cobros en al menos " + usoMinSemanasConCobro + " semanas (tienes "
                    + c.semanasConCobros() + ")");
        }
        if (c.cantidadCobros() < usoMinCobros) {
            faltas.add("necesitas al menos " + usoMinCobros + " cobros recibidos (tienes " + c.cantidadCobros() + ")");
        }
        return faltas.isEmpty() ? Optional.empty() : Optional.of(String.join("; ", faltas));
    }
}
