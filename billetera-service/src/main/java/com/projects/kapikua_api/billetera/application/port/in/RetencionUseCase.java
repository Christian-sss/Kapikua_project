package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

/**
 * Lo que créditos pide para la retención (CU-06): la configura al desembolsar y la desactiva cuando el préstamo se
 * paga o se revoca el cargo. Billetera aparta el porcentaje en cada cobro. Ambas son idempotentes y exigen una
 * transacción abierta por quien llama.
 */
public interface RetencionUseCase {
    Result<Void, ErrorBilletera> configurar(UsuarioId usuarioId, int porcentaje, Long prestamoId);

    Result<Void, ErrorBilletera> desactivar(UsuarioId usuarioId, Long prestamoId);
}
