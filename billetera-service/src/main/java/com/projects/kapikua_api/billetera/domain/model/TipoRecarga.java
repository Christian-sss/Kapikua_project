package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;

/**
 * Recarga con código de pago en efectivo (CU-17). Las cargas iniciales de los scripts de datos usan el mismo código,
 * así que también cuentan para el tope de recargas del mes.
 */
public final class TipoRecarga implements TipoTransaccion {
    @Override
    public String codigo() {
        return "RECARGA";
    }

    /** RN-34: hasta el tope por operación y lo que falta para el saldo máximo; RN-03: tope de recargas del mes. */
    @Override
    public Result<Void, ErrorBilletera> validarTopes(Billetera billetera, Dinero monto, AcumuladoMensual acumulado,
                                                     Topes topes) {
        return TipoTransaccion.super.validarTopes(billetera, monto, acumulado, topes)
                .flatMap(ignorado -> billetera.validarAcreditacion(monto, topes.saldoMaximo(), false))
                .flatMap(ignorado -> {
                    var recargado = acumulado.recargas();
                    if (recargado.sumar(monto).mayorQue(topes.recargasMes())) {
                        return Result.err(new ErrorBilletera.TopeRecargasMes(recargado.faltaPara(topes.recargasMes())));
                    }
                    return Result.ok();
                });
    }

    /** Lo máximo que se puede recargar ahora (CU-17, paso 2). */
    public static Dinero maximo(Billetera billetera, AcumuladoMensual acumulado, Topes topes) {
        var maximo = topes.porOperacion();
        var porSaldo = billetera.puedeRecibir(topes.saldoMaximo());
        var porMes = acumulado.recargas().faltaPara(topes.recargasMes());
        if (porSaldo.menorQue(maximo)) maximo = porSaldo;
        if (porMes.menorQue(maximo)) maximo = porMes;
        return maximo;
    }
}
