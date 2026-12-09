package com.projects.kapikua_api.asistente.domain.model;

import java.util.Locale;

/**
 * Lista de acciones permitidas (ADR-22). El modelo solo puede elegir una de estas; cualquier otra cosa se toma como
 * {@link #CONVERSAR}. Las que preparan una operación guardan un borrador y llevan a la pantalla de Kapikua, donde el
 * cliente revisa, edita y confirma con su código. Ninguna ejecuta nada.
 */
public enum Accion {
    CONSULTAR_SALDO(null, "Te muestro tu saldo según tu billetera."),
    VER_MOVIMIENTOS(null, "Estos son tus últimos movimientos."),
    CONSULTAR_PRESTAMO(null, "Este es el estado de tu préstamo."),
    CONSULTAR_NIVEL(null, "Este es tu nivel de crédito."),
    PAGAR_CUOTA("/credito/pagar", "Preparé el pago de tu cuota. Revisa el monto en la pantalla de pago y confírmalo tú."),
    TRANSFERIR("/billetera/transferir", "Preparé tu transferencia. En la pantalla escribe el celular de destino, revisa el monto y confírmala con tu código."),
    RETIRAR("/billetera/retirar", "Preparé tu retiro. Revisa el monto en la pantalla y confírmalo con tu código."),
    RECARGAR("/billetera/recargar", "Preparé tu recarga. Revisa el monto en la pantalla y sigue los pasos para pagarla."),
    SIMULAR_CREDITO("/credito/simular", "Preparé la simulación. En la pantalla puedes cambiar el monto y las cuotas."),
    CONVERSAR(null, "Puedo ayudarte a consultar tu saldo, tus movimientos, tu préstamo o tu nivel, y a preparar transferencias, retiros, recargas, pagos de cuota o simulaciones de crédito.");

    private final String pantalla;
    private final String respuestaPorDefecto;

    Accion(String pantalla, String respuestaPorDefecto) {
        this.pantalla = pantalla;
        this.respuestaPorDefecto = respuestaPorDefecto;
    }

    /** Pantalla de Kapikua donde el cliente confirma; {@code null} en las acciones que solo consultan. */
    public String pantalla() {
        return pantalla;
    }

    public boolean preparaOperacion() {
        return pantalla != null;
    }

    public String respuestaPorDefecto() {
        return respuestaPorDefecto;
    }

    /** Lo que diga el modelo se compara con la lista; lo que no está en ella es {@link #CONVERSAR}. */
    public static Accion desdeTexto(String texto) {
        if (texto == null) return CONVERSAR;
        var normalizado = texto.strip().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        for (var a : values()) if (a.name().equals(normalizado)) return a;
        return CONVERSAR;
    }
}
