package com.projects.kapikua_api.asistente.infrastructure.adapter.out.modelo;

import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Interruptor de circuito del proveedor (ADR-22, fallas y demoras): tras {@code umbral} fallas seguidas deja de llamarlo
 * durante {@code pausa}, y el cliente recibe de inmediato el mensaje de continuidad manual en vez de esperar 20 s cada
 * vez. Pasada la pausa deja pasar una llamada de prueba; si sale bien, se cierra.
 */
public class ModeloConCircuito implements ModeloLenguaje {
    private static final Logger log = LoggerFactory.getLogger(ModeloConCircuito.class);

    private final ModeloLenguaje modelo;
    private final Clock clock;
    private final int umbral;
    private final Duration pausa;
    private int fallasSeguidas;
    private Instant abiertoHasta = Instant.MIN;
    private boolean probando;

    public ModeloConCircuito(ModeloLenguaje modelo, Clock clock, int umbral, Duration pausa) {
        this.modelo = modelo;
        this.clock = clock;
        this.umbral = umbral;
        this.pausa = pausa;
    }

    @Override
    public Result<Interpretacion, ErrorAsistente> interpretar(List<Mensaje> historial, Duration espera) {
        if (!permitir()) return Result.err(new ErrorAsistente.ModeloNoDisponible());
        Result<Interpretacion, ErrorAsistente> resultado;
        try {
            resultado = modelo.interpretar(historial, espera);
        } catch (RuntimeException e) {
            resultado = Result.err(new ErrorAsistente.ModeloNoDisponible());
        }
        if (resultado.esOk()) cerrar(); else fallo();
        return resultado;
    }

    private synchronized boolean permitir() {
        if (clock.instant().isBefore(abiertoHasta)) return false;
        if (abiertoHasta != Instant.MIN) {
            if (probando) return false;
            probando = true;
        }
        return true;
    }

    private synchronized void cerrar() {
        if (abiertoHasta != Instant.MIN) log.info("asistente.ia circuito=cerrado");
        fallasSeguidas = 0;
        abiertoHasta = Instant.MIN;
        probando = false;
    }

    private synchronized void fallo() {
        fallasSeguidas++;
        if (fallasSeguidas >= umbral || probando) {
            abiertoHasta = clock.instant().plus(pausa);
            probando = false;
            log.warn("asistente.ia circuito=abierto pausa_s={}", pausa.toSeconds());
        }
    }
}
