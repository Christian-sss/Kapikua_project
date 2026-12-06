package com.projects.kapikua_gateway;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class BloqueoInternoFilterTest {
    private final BloqueoInternoFilter filtro = new BloqueoInternoFilter();

    private record Resultado(HttpStatus estado, boolean paso) {}

    private Resultado ejecutar(String ruta) {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get(ruta));
        var paso = new AtomicBoolean();
        filtro.filter(exchange, e -> { paso.set(true); return Mono.empty(); }).block();
        var codigo = exchange.getResponse().getStatusCode();
        return new Resultado(codigo == null ? null : HttpStatus.valueOf(codigo.value()), paso.get());
    }

    @Test
    void respondeNotFoundYNoLlegaAlMonolitoEnRutasInternas() {
        assertThat(ejecutar("/internal/desembolsos")).isEqualTo(new Resultado(HttpStatus.NOT_FOUND, false));
        assertThat(ejecutar("/internal")).isEqualTo(new Resultado(HttpStatus.NOT_FOUND, false));
    }

    @Test
    void dejaPasarTodoLoDemas() {
        assertThat(ejecutar("/billetera").paso()).isTrue();
        assertThat(ejecutar("/login").paso()).isTrue();
        assertThat(ejecutar("/internalizar").paso()).isTrue();
    }
}
