package com.projects.kapikua_gateway;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/** Las rutas {@code /internal/**} son solo entre servicios: el gateway nunca las deja pasar. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BloqueoInternoFilter implements WebFilter {
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var ruta = exchange.getRequest().getPath().pathWithinApplication().value();
        if (ruta.equals("/internal") || ruta.startsWith("/internal/")) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }
}
