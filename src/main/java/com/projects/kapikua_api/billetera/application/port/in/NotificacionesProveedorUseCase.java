package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;

import java.time.Instant;

/**
 * Notificaciones de la red de recaudación (ADR-04). El adaptador web ya verificó la firma HMAC; aquí se valida que el
 * sello de tiempo sea reciente (RNF-20) y se procesa una sola vez por referencia del proveedor (RNF-07).
 */
public interface NotificacionesProveedorUseCase {
    enum Resultado { ACREDITADA, YA_PROCESADA, POR_DEVOLVER }

    record DepositoNotificado(String referencia, String referenciaProveedor, Dinero monto) {
    }

    Result<Resultado, ErrorBilletera> depositoRecibido(DepositoNotificado deposito, Instant firmadoEn);
}
