package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.domain.model.CuentaDestino;

import java.util.Optional;

public interface CuentaDestinoRepositoryPort {
    Optional<CuentaDestino> deBilletera(Long billeteraId);

    /** Registra la cuenta o reemplaza la vigente de la billetera. */
    CuentaDestino guardar(CuentaDestino cuenta);
}
