package com.projects.kapikua_api.shared.parametros;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import org.springframework.core.ParameterizedTypeReference;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lee los parámetros vigentes de cumplimiento-service ({@code GET /internal/parametros/vigentes}). Reemplaza a
 * {@code ParametroService} en los demás contextos y conserva sus métodos. Guarda en memoria, por fecha, la tabla de
 * parámetros vigentes durante 5 minutos.
 */
public class ParametrosCliente {
    public static final Duration VIGENCIA_CACHE = Duration.ofMinutes(5);
    private static final ParameterizedTypeReference<Map<String, BigDecimal>> TABLA = new ParameterizedTypeReference<>() {};

    private record Entrada(Map<String, BigDecimal> valores, Instant vence) {}

    private final ClienteInterno cliente;
    private final Clock clock;
    private final Map<LocalDate, Entrada> cache = new ConcurrentHashMap<>();

    public ParametrosCliente(ClienteInterno cliente, Clock clock) {
        this.cliente = cliente;
        this.clock = clock;
    }

    public Result<BigDecimal, ParametroError> valorVigente(String codigo, LocalDate fecha) {
        return switch (tabla(fecha)) {
            case Result.Ok<Map<String, BigDecimal>, ParametroError> ok -> {
                var valor = ok.valor().get(codigo);
                yield valor == null
                        ? Result.err(new ParametroError.NoVigente(codigo, fecha))
                        : Result.ok(valor);
            }
            case Result.Err<Map<String, BigDecimal>, ParametroError> err -> Result.err(err.error());
        };
    }

    public Map<String, BigDecimal> vigentes(LocalDate fecha) {
        return switch (tabla(fecha)) {
            case Result.Ok<Map<String, BigDecimal>, ParametroError> ok -> ok.valor();
            case Result.Err<Map<String, BigDecimal>, ParametroError> err ->
                    throw new IllegalStateException(err.error().mensaje());
        };
    }

    private Result<Map<String, BigDecimal>, ParametroError> tabla(LocalDate fecha) {
        var ahora = clock.instant();
        var guardada = cache.get(fecha);
        if (guardada != null && ahora.isBefore(guardada.vence())) return Result.ok(guardada.valores());

        return switch (cliente.get("/internal/parametros/vigentes?fecha={fecha}", TABLA, fecha.toString())) {
            case Result.Ok<Map<String, BigDecimal>, ?> ok -> {
                var valores = Map.copyOf(ok.valor());
                cache.put(fecha, new Entrada(valores, ahora.plus(VIGENCIA_CACHE)));
                yield Result.ok(valores);
            }
            case Result.Err<Map<String, BigDecimal>, ?> err ->
                    Result.err(new ParametroError.ServicioNoDisponible(err.error().mensaje()));
        };
    }
}
