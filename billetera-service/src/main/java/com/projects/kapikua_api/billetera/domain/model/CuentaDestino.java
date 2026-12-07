package com.projects.kapikua_api.billetera.domain.model;

import java.time.OffsetDateTime;
import java.util.Objects;

/** Cuenta bancaria propia del cliente a la que retira (RN-35). Una vigente por billetera. */
public record CuentaDestino(Long id, Long billeteraId, Cci cci, String banco, String titular,
                            OffsetDateTime fechaRegistro) {
    public CuentaDestino {
        Objects.requireNonNull(billeteraId);
        Objects.requireNonNull(cci);
        Objects.requireNonNull(banco);
        Objects.requireNonNull(titular);
        Objects.requireNonNull(fechaRegistro);
    }

    public static CuentaDestino registrar(Long billeteraId, Cci cci, String banco, String titular,
                                          OffsetDateTime ahora) {
        return new CuentaDestino(null, billeteraId, cci, banco, titular, ahora);
    }

    public CuentaDestino conId(Long id) {
        return new CuentaDestino(id, billeteraId, cci, banco, titular, fechaRegistro);
    }
}
