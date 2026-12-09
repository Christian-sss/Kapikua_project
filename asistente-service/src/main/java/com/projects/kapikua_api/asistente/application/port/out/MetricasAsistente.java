package com.projects.kapikua_api.asistente.application.port.out;

/**
 * Métricas de uso del asistente (ADR-22): cuántos mensajes, cuántos errores y cuánto tarda el modelo. Nunca reciben el
 * contenido de los mensajes ni datos del cliente.
 */
public interface MetricasAsistente {
    /** Un mensaje del cliente llegó al servicio y pasó las validaciones. */
    void mensajeRecibido();

    /** Una llamada al modelo terminó: {@code ok}, {@code error}, {@code tiempo_agotado}, {@code falla}... */
    void llamadaAlModelo(String resultado, long milisegundos);

    /** El servicio rechazó el mensaje por un límite: {@code limite_diario} o {@code presupuesto_mensual}. */
    void rechazo(String motivo);
}
