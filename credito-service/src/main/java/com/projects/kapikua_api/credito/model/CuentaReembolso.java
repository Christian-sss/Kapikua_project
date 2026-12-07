package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.shared.Dinero;

import java.util.Objects;

/**
 * Lo que el aval pagó por el deudor y lo que el deudor ya le reembolsó (RN-33). La diferencia es la deuda del deudor
 * con el aval, sin intereses ni cargos.
 */
public record CuentaReembolso(Dinero pagado, Dinero reembolsado) {
    public static final CuentaReembolso NINGUNA = new CuentaReembolso(Dinero.CERO, Dinero.CERO);

    public CuentaReembolso {
        Objects.requireNonNull(pagado);
        Objects.requireNonNull(reembolsado);
        if (pagado.menorQue(reembolsado)) {
            throw new IllegalArgumentException("Lo reembolsado no puede superar lo que pagó el aval");
        }
    }

    public Dinero deuda() {
        return pagado.restar(reembolsado);
    }

    CuentaReembolso conPago(Dinero monto) {
        return new CuentaReembolso(pagado.sumar(monto), reembolsado);
    }

    CuentaReembolso conReembolso(Dinero monto) {
        return new CuentaReembolso(pagado, reembolsado.sumar(monto));
    }
}
