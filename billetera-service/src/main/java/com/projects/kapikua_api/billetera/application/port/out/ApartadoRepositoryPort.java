package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.shared.Dinero;

import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * Registro de los apartados y liberaciones por referencia (tabla billetera.apartado): hace idempotentes las
 * llamadas de créditos, que no crean una transacción. Repetir una referencia devuelve el monto de la primera vez.
 */
public interface ApartadoRepositoryPort {
    enum Tipo { RETENCION, APARTAR, LIBERAR }

    Optional<Dinero> porReferencia(String referencia);

    void registrar(String referencia, Long billeteraId, Tipo tipo, Dinero monto, OffsetDateTime fecha);
}
