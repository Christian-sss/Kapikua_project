package com.projects.kapikua_api.billetera.application.port.in;

/** Despachador de la bandeja de salida (ADR-03): envía al banco las órdenes de retiro pendientes. */
public interface DespacharOrdenesUseCase {
    /** Devuelve cuántas órdenes intentó enviar. */
    int despachar();
}
