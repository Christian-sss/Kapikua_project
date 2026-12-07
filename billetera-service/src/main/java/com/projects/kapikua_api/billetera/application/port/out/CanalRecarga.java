package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.shared.Dinero;

import java.time.OffsetDateTime;
import java.util.Optional;

/** Red de recaudación (simulada). Un Optional vacío significa que la red no respondió. */
public interface CanalRecarga {
    record EstadoPago(boolean pagado, String referenciaProveedor, Dinero monto) {
        public static final EstadoPago SIN_PAGO = new EstadoPago(false, null, null);
    }

    Optional<String> generarCodigoPago(String referencia, Dinero monto, OffsetDateTime venceEn);

    /** Para la conciliación diaria (CU-19). */
    Optional<EstadoPago> consultarEstado(String referencia);
}
