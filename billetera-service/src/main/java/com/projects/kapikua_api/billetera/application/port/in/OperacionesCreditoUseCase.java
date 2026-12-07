package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

/**
 * Lo que Crédito pide a la billetera: desembolsar, apartar para la cuota, cobrar y reembolsar al aval.
 * Salvo {@code verificarIngreso}, cada operación exige una transacción abierta por quien llama, y todas son
 * idempotentes por la referencia: repetirla no vuelve a mover dinero (API interna {@code /internal/**}).
 */
public interface OperacionesCreditoUseCase {
    Result<Void, ErrorBilletera> verificarIngreso(UsuarioId usuarioId, Dinero monto);

    Result<Long, ErrorBilletera> acreditarDesembolso(UsuarioId usuarioId, Dinero monto, String referencia,
                                                     String descripcion);

    /** Aparta hasta {@code monto} del saldo disponible; devuelve lo apartado (el de la primera vez si se repite). */
    Result<Dinero, ErrorBilletera> apartar(UsuarioId usuarioId, Dinero monto, String referencia);

    /** Libera hasta {@code monto} del apartado; devuelve lo liberado (el de la primera vez si se repite). */
    Result<Dinero, ErrorBilletera> liberarApartado(UsuarioId usuarioId, Dinero monto, String referencia);

    Result<Cargo, ErrorBilletera> cobrar(UsuarioId usuarioId, Dinero monto, Dinero usarApartado, boolean exigirTodo,
                                         boolean anticipado, String referencia, String descripcion);

    /**
     * Transfiere del deudor a su aval lo que se le reembolsa (RN-33). Es idempotente por la referencia: si ya
     * existe, devuelve el cargo con {@code nuevo = false}.
     */
    Result<Cargo, ErrorBilletera> reembolsarAval(UsuarioId deudor, UsuarioId aval, Dinero monto, String referencia,
                                                 String descripcion);
}
