package com.projects.kapikua_api.asistente.infrastructure.adapter.out.metricas;

import com.projects.kapikua_api.asistente.application.port.out.MetricasAsistente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Contadores en memoria (mensajes, rechazos, llamadas al modelo por resultado, latencia total y máxima) que se vuelcan al
 * registro cada 10 minutos. Solo números: nunca el contenido de los mensajes ni datos del cliente (ADR-22).
 */
@Component
class MetricasEnMemoria implements MetricasAsistente {
    private static final Logger log = LoggerFactory.getLogger(MetricasEnMemoria.class);

    private final LongAdder mensajes = new LongAdder();
    private final Map<String, LongAdder> llamadas = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> rechazos = new ConcurrentHashMap<>();
    private final LongAdder milisegundos = new LongAdder();
    private final AtomicLong maximo = new AtomicLong();

    @Override
    public void mensajeRecibido() {
        mensajes.increment();
    }

    @Override
    public void llamadaAlModelo(String resultado, long ms) {
        llamadas.computeIfAbsent(resultado, k -> new LongAdder()).increment();
        milisegundos.add(ms);
        maximo.accumulateAndGet(ms, Math::max);
    }

    @Override
    public void rechazo(String motivo) {
        rechazos.computeIfAbsent(motivo, k -> new LongAdder()).increment();
    }

    Map<String, Long> instantanea() {
        var datos = new TreeMap<String, Long>();
        datos.put("mensajes", mensajes.sum());
        llamadas.forEach((k, v) -> datos.put("modelo." + k, v.sum()));
        rechazos.forEach((k, v) -> datos.put("rechazo." + k, v.sum()));
        var total = llamadas.values().stream().mapToLong(LongAdder::sum).sum();
        datos.put("modelo.total", total);
        datos.put("modelo.ms_promedio", total == 0 ? 0 : milisegundos.sum() / total);
        datos.put("modelo.ms_maximo", maximo.get());
        return datos;
    }

    @Scheduled(fixedRateString = "${kapikua.asistente.metricas.cada:PT10M}", initialDelayString = "${kapikua.asistente.metricas.cada:PT10M}")
    void volcar() {
        log.info("asistente.metricas {}", instantanea());
    }
}
