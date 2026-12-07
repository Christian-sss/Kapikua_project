package com.projects.kapikua_api.shared.mensajeria;

import org.springframework.transaction.support.TransactionOperations;

import java.util.UUID;

/**
 * Base para los consumidores: marca el evento y ejecuta la acción en la misma transacción. Si la acción falla, la
 * marca se deshace y el reintento vuelve a procesar; si el evento ya estaba procesado, no hace nada.
 */
public class ConsumoIdempotente {
    private final RegistroEventosProcesados registro;
    private final TransactionOperations transaccion;

    public ConsumoIdempotente(RegistroEventosProcesados registro, TransactionOperations transaccion) {
        this.registro = registro;
        this.transaccion = transaccion;
    }

    /** @return {@code true} si se procesó; {@code false} si era un duplicado. */
    public boolean procesar(UUID idEvento, Runnable accion) {
        return Boolean.TRUE.equals(transaccion.execute(estado -> {
            if (!registro.marcar(idEvento)) return false;
            accion.run();
            return true;
        }));
    }
}
