package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

/** CU-18 – Retirar saldo a la cuenta bancaria propia, en dos fases con bandeja de salida (ADR-03). */
public interface RetirarUseCase {
    record PreparacionRetiro(Dinero monto, String cciEnmascarado, String banco, String referencia,
                             String codigoMostrado) {}

    /** RN-36: lo máximo que se puede retirar ahora (tope por operación y saldo retirable). */
    Result<Dinero, ErrorBilletera> maximo(UsuarioId usuarioId);

    Result<PreparacionRetiro, ErrorBilletera> preparar(UsuarioId usuarioId, Dinero monto, String referencia);

    /** Fase 1: pasa el monto a tránsito, registra el Retiro SOLICITADO y escribe la orden en la bandeja. */
    Result<Long, ErrorBilletera> retirar(UsuarioId usuarioId, Dinero monto, String referencia, String codigo);

    Optional<DetalleRetiro> detalle(UsuarioId usuarioId, Long retiroId);
}
