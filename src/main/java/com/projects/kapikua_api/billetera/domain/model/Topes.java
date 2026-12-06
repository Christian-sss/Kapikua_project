package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;

/** Topes SBS vigentes: por operación (RN-01), saldo máximo (RN-02), recargas (RN-03) y pagos (RN-04) del mes. */
public record Topes(Dinero porOperacion, Dinero saldoMaximo, Dinero pagosMes, Dinero recargasMes) {
    public static Topes desdeUit(BigDecimal uit, BigDecimal factorOperacion, BigDecimal factorSaldo,
                                 BigDecimal factorPagos, BigDecimal factorRecargas) {
        var u = Dinero.de(uit);
        return new Topes(u.multiplicar(factorOperacion), u.multiplicar(factorSaldo),
                u.multiplicar(factorPagos), u.multiplicar(factorRecargas));
    }
}
