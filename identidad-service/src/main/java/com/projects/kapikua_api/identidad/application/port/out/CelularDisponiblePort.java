package com.projects.kapikua_api.identidad.application.port.out;

/** Lo que identidad pregunta a Billetera durante el registro: si el celular ya tiene billetera. */
public interface CelularDisponiblePort {
    boolean estaLibre(String celular);
}
