package com.projects.kapikua_api.identidad.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.identidad.application.port.out.RetoCaptchaRepositoryPort;
import com.projects.kapikua_api.identidad.domain.model.RetoCaptcha;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Los retos de captcha pendientes viven en memoria, igual que los códigos de un solo uso. Se limpian los vencidos al
 * guardar uno nuevo y, si aun así se acumulan demasiados, se descartan todos.
 */
@Component
class RetoCaptchaEnMemoriaAdapter implements RetoCaptchaRepositoryPort {
    private static final int MAXIMO_PENDIENTES = 5_000;

    private final Map<String, RetoCaptcha> pendientes = new ConcurrentHashMap<>();

    @Override
    public void guardar(String id, RetoCaptcha reto, Instant ahora) {
        pendientes.values().removeIf(p -> p.vencido(ahora));
        if (pendientes.size() >= MAXIMO_PENDIENTES) pendientes.clear();
        pendientes.put(id, reto);
    }

    @Override
    public Optional<RetoCaptcha> retirar(String id) {
        return Optional.ofNullable(pendientes.remove(id));
    }

    /** Solo para las pruebas: el número que espera un reto todavía guardado. */
    Optional<String> numeroEsperado(String id) {
        return Optional.ofNullable(pendientes.get(id)).map(RetoCaptcha::numero);
    }
}
