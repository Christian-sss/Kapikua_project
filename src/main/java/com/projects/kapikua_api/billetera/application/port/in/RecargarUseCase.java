package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

/** CU-17: el cliente pide un código de pago y lo paga en efectivo en un agente o banco de la red. */
public interface RecargarUseCase {
    /** Lo máximo que puede recargar ahora (RN-34 y RN-03). */
    Result<Dinero, ErrorBilletera> maximo(UsuarioId usuarioId);

    /** Registra la recarga PENDIENTE con el código de pago. La referencia evita el doble envío del formulario. */
    Result<Long, ErrorBilletera> solicitar(UsuarioId usuarioId, Dinero monto, String referencia);

    Optional<DetalleRecarga> detalle(UsuarioId usuarioId, Long recargaId);
}
