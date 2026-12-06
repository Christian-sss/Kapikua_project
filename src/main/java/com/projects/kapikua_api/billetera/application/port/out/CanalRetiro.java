package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.domain.model.Cci;
import com.projects.kapikua_api.shared.Dinero;

import java.util.Optional;

/** Banco (simulado). Un Optional vacío o SinRespuesta significa que el banco no respondió. */
public interface CanalRetiro {
    record TitularCuenta(boolean coincide, String banco, String titular) {}

    record OrdenRetiro(String referencia, Cci cci, Dinero monto) {}

    sealed interface RespuestaOrden {
        record Aceptada(String referenciaBanco) implements RespuestaOrden {}

        record Rechazada(String motivo) implements RespuestaOrden {}

        record SinRespuesta(String detalle) implements RespuestaOrden {}
    }

    record EstadoEnBanco(boolean recibida, boolean completada, boolean rechazada, String referenciaBanco,
                         String motivo) {
        public static final EstadoEnBanco DESCONOCIDA = new EstadoEnBanco(false, false, false, null, null);
    }

    /** RN-35: si el titular de la cuenta tiene el DNI del cliente. */
    Optional<TitularCuenta> validarTitular(Cci cci, String dni);

    /** Se puede reenviar con la misma referencia: el banco no duplica la orden. */
    RespuestaOrden enviarOrden(OrdenRetiro orden);

    /** Para la conciliación diaria (CU-19). */
    Optional<EstadoEnBanco> consultarEstado(String referencia);
}
