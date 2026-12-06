package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;

/**
 * Cambios de estado de una billetera pedidos desde otro contexto.
 * {@code bloquearPorCumplimiento} exige una transacción abierta por quien llama.
 */
public interface EstadoBilleteraUseCase {
    Result<Void, ErrorBilletera> bloquearPorCumplimiento(Long billeteraId, String motivo);

    Result<Void, ErrorBilletera> retener(Long billeteraId, String motivo);

    Result<Void, ErrorBilletera> reactivar(Long billeteraId);
}
