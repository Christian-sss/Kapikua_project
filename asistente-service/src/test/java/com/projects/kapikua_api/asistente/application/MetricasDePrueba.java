package com.projects.kapikua_api.asistente.application;

import com.projects.kapikua_api.asistente.application.port.out.MetricasAsistente;

import java.util.ArrayList;
import java.util.List;

class MetricasDePrueba implements MetricasAsistente {
    int mensajes;
    final List<String> llamadas = new ArrayList<>();
    final List<String> rechazos = new ArrayList<>();

    @Override public void mensajeRecibido() { mensajes++; }
    @Override public void llamadaAlModelo(String resultado, long ms) { llamadas.add(resultado); }
    @Override public void rechazo(String motivo) { rechazos.add(motivo); }
}
