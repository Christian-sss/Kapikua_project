package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * ADR-22: la pantalla de una operación lee el borrador que preparó el asistente para precargar sus campos. Solo
 * precarga: el cliente revisa, edita y confirma con su código, y la operación vuelve a validarse completa.
 */
public interface PrecargaAsistenteUseCase {
    enum Operacion { TRANSFERIR, RETIRAR, RECARGAR }

    /** {@code monto} puede ser nulo (el cliente lo escribe en la pantalla). */
    record Precarga(BigDecimal monto) {}

    /** Vacío si no hay borrador, no es del cliente, venció o es de otra operación. */
    Optional<Precarga> precarga(UsuarioId usuarioId, String borrador, Operacion operacion);
}
