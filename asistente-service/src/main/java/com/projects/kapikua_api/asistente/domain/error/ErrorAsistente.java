package com.projects.kapikua_api.asistente.domain.error;

import com.projects.kapikua_api.shared.ErrorDominio;

/** Lo que puede salir mal al conversar con el asistente. Viaja en {@code Result}; no se lanza como excepción. */
public sealed interface ErrorAsistente extends ErrorDominio {
    /** El cliente no otorgó (o revocó) el consentimiento específico para el asistente (Ley 29733). */
    record ConsentimientoRequerido() implements ErrorAsistente {
        public String codigo() { return "CONSENTIMIENTO_REQUERIDO"; }
        public String mensaje() { return "Para usar el asistente necesitamos tu consentimiento."; }
    }

    /** Se acabaron los mensajes del día (ADR-22: 30 por cliente). */
    record LimiteDiarioAlcanzado(int maximo) implements ErrorAsistente {
        public String codigo() { return "LIMITE_DIARIO"; }
        public String mensaje() {
            return "Llegaste al límite de " + maximo + " mensajes por día. Podrás seguir mañana; mientras tanto, usa las pantallas de Kapikua.";
        }
    }

    /** El modelo tardó más del tiempo de espera, falló o no está configurado: el cliente sigue a mano. */
    record ModeloNoDisponible() implements ErrorAsistente {
        public String codigo() { return "MODELO_NO_DISPONIBLE"; }
        public String mensaje() {
            return "El asistente no pudo responder en este momento. Puedes continuar desde las pantallas de Kapikua.";
        }
    }

    /** Se agotó el tope mensual de llamadas al proveedor del modelo (control de costos): el cliente sigue a mano. */
    record PresupuestoMensualAgotado() implements ErrorAsistente {
        public String codigo() { return "PRESUPUESTO_MENSUAL_AGOTADO"; }
        public String mensaje() {
            return "El asistente no está disponible por ahora. Puedes continuar desde las pantallas de Kapikua.";
        }
    }

    /** Identidad no respondió: sin poder verificar el consentimiento, el asistente no envía nada al modelo. */
    record ConsentimientoNoVerificable() implements ErrorAsistente {
        public String codigo() { return "CONSENTIMIENTO_NO_VERIFICABLE"; }
        public String mensaje() { return "No pudimos verificar tu consentimiento. Intenta de nuevo en un momento."; }
    }

    /** Un servicio dueño del dato (billetera, créditos, evaluación) no respondió a la consulta de solo lectura. */
    record DatosNoDisponibles() implements ErrorAsistente {
        public String codigo() { return "DATOS_NO_DISPONIBLES"; }
        public String mensaje() { return "No pudimos consultar tus datos en este momento."; }
    }

    record MensajeInvalido(String motivo) implements ErrorAsistente {
        public String codigo() { return "MENSAJE_INVALIDO"; }
        public String mensaje() { return motivo; }
    }

    /** No existe, es de otro cliente, la borró o ya pasó el plazo de conservación: para el cliente es lo mismo. */
    record ConversacionNoEncontrada() implements ErrorAsistente {
        public String codigo() { return "CONVERSACION_NO_ENCONTRADA"; }
        public String mensaje() { return "No encontramos esa conversación."; }
    }
}
