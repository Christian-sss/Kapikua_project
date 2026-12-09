package com.projects.kapikua_api.shared.identidad;

public enum TipoConsentimiento {
    TERMINOS_SERVICIO,
    EVALUACION_CON_BILLETERA,
    ENVIO_DATOS_EFA,
    GARANTIA_AVAL,
    /** ADR-22: enviar datos minimizados del cliente al proveedor del asistente inteligente (Ley 29733). */
    ASISTENTE_IA
}
