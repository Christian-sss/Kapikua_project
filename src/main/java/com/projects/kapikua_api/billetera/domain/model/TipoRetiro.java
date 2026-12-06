package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;

/** Retiro a una cuenta bancaria propia (CU-18): exige código de un solo uso y saldo retirable (RN-36). */
public final class TipoRetiro implements TipoTransaccion {
    @Override
    public String codigo() {
        return "RETIRO";
    }

    @Override
    public boolean requiereCodigoDeUnUso() {
        return true;
    }

    @Override
    public Result<Void, ErrorBilletera> validarTopes(Billetera billetera, Dinero monto, AcumuladoMensual acumulado,
                                                     Topes topes) {
        return billetera.validarSalida()
                .flatMap(ignorado -> TipoTransaccion.super.validarTopes(billetera, monto, acumulado, topes))
                .flatMap(ignorado -> billetera.saldoDisponible().menorQue(monto)
                        ? Result.err(new ErrorBilletera.SaldoInsuficiente()) : Result.ok());
    }
}
