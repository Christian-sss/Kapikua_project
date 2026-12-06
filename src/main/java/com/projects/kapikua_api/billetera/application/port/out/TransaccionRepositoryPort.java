package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.application.port.in.LineaCobro;
import com.projects.kapikua_api.billetera.application.port.in.LineaMovimiento;
import com.projects.kapikua_api.billetera.domain.model.AcumuladoMensual;
import com.projects.kapikua_api.billetera.domain.model.Transaccion;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Registro de transacciones y consultas de movimientos, acumulados y cobros. */
public interface TransaccionRepositoryPort {
    Optional<Transaccion> porReferencia(String referencia);

    Optional<Transaccion> porId(Long transaccionId);

    Transaccion registrar(Transaccion transaccion);

    AcumuladoMensual acumulado(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta);

    List<LineaMovimiento> movimientos(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta, int limite);

    List<LineaCobro> cobrosRecibidos(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta);
}
