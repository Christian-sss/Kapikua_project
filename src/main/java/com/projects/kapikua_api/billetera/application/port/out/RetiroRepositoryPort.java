package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.domain.model.Retiro;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface RetiroRepositoryPort {
    Retiro guardar(Retiro retiro);

    Optional<Retiro> porId(Long retiroId);

    Optional<Retiro> porReferencia(String referencia);

    /** Lee el retiro bloqueando su fila hasta el fin de la transacción: el despachador y el banco no se pisan. */
    Optional<Retiro> bloquear(Long retiroId);

    /** CU-19: ids de los retiros creados en el período más los que siguen abiertos. */
    List<Long> paraConciliar(OffsetDateTime desde, OffsetDateTime hasta);
}
