package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

/** CU-18, «extend» Registrar cuenta de destino propia (RN-35). */
public interface CuentaDestinoUseCase {
    record VistaCuenta(String cciEnmascarado, String banco, String titular) {}

    /** El banco confirmó que el titular tiene el DNI del cliente; falta el código de un solo uso. */
    record VerificacionCuenta(String cci, String cciEnmascarado, String banco, String titular, String codigoMostrado) {}

    Optional<VistaCuenta> cuenta(UsuarioId usuarioId);

    Result<VerificacionCuenta, ErrorBilletera> verificar(UsuarioId usuarioId, String cci);

    Result<Void, ErrorBilletera> registrar(UsuarioId usuarioId, String cci, String codigo);
}
