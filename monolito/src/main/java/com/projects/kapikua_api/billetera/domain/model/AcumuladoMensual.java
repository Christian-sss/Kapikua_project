package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.shared.Dinero;

/** Lo que la billetera ya movió en el mes: pagos y transferencias enviados (RN-04) y recargas (RN-03). */
public record AcumuladoMensual(Dinero pagosYTransferencias, Dinero recargas) {
    public static final AcumuladoMensual VACIO = new AcumuladoMensual(Dinero.CERO, Dinero.CERO);

    public AcumuladoMensual(Dinero pagosYTransferencias) {
        this(pagosYTransferencias, Dinero.CERO);
    }
}
