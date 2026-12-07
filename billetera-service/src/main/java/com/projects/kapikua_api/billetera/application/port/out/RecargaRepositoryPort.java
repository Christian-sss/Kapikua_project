package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.domain.model.Recarga;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface RecargaRepositoryPort {
    Recarga guardar(Recarga recarga);

    Optional<Recarga> porId(Long recargaId);

    Optional<Recarga> porReferencia(String referencia);

    Optional<Recarga> porReferenciaProveedor(String referenciaProveedor);

    /** CU-19: ids de las recargas creadas en el período más las que siguen PENDIENTE. */
    List<Long> paraConciliar(OffsetDateTime desde, OffsetDateTime hasta);
}
