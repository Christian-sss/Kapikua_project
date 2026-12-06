package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.LocalDate;
import java.util.Optional;

/** Lo que ve el titular en su billetera: saldo, topes, movimientos y comprobantes. */
public interface ResumenBilleteraUseCase {
    Result<ResumenBilletera, ErrorBilletera> resumen(UsuarioId usuarioId, LocalDate desde, LocalDate hasta);

    Optional<Comprobante> comprobante(UsuarioId usuarioId, Long transaccionId);
}
