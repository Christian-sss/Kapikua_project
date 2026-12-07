package com.projects.kapikua_api.credito.dto;

import com.projects.kapikua_api.shared.Dinero;

import java.util.Objects;

/** Lo que créditos envía a evaluación: monto, cuotas semanales y destino. */
public record SolicitudCredito(Dinero monto, int cuotas, Destino destino) {
    public SolicitudCredito {
        Objects.requireNonNull(monto);
        Objects.requireNonNull(destino);
    }
}
