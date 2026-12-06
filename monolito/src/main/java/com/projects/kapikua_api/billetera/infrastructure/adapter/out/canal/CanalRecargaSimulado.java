package com.projects.kapikua_api.billetera.infrastructure.adapter.out.canal;

import com.projects.kapikua_api.billetera.application.port.out.CanalRecarga;
import com.projects.kapikua_api.shared.Dinero;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Red de recaudación simulada (ADR-01). Entrega códigos de pago de 10 dígitos y guarda en memoria qué se pagó, para
 * que el simulador envíe la notificación firmada y la conciliación pueda consultar el estado. Con
 * kapikua.canal-recarga.disponible=false simula que la red no responde.
 */
@Component
public class CanalRecargaSimulado implements CanalRecarga {
    public record Orden(String referencia, String codigo, Dinero monto, OffsetDateTime venceEn,
                        String referenciaProveedor) {
        boolean pagada() {
            return referenciaProveedor != null;
        }
    }

    private final SecureRandom azar = new SecureRandom();
    private final Map<String, Orden> porReferencia = new ConcurrentHashMap<>();
    private final Map<String, String> referenciaPorCodigo = new ConcurrentHashMap<>();
    private volatile boolean disponible;

    public CanalRecargaSimulado(@Value("${kapikua.canal-recarga.disponible:true}") boolean disponible) {
        this.disponible = disponible;
    }

    public void simularDisponibilidad(boolean disponible) {
        this.disponible = disponible;
    }

    @Override
    public Optional<String> generarCodigoPago(String referencia, Dinero monto, OffsetDateTime venceEn) {
        if (!disponible) return Optional.empty();
        var existente = porReferencia.get(referencia);
        if (existente != null) return Optional.of(existente.codigo());
        String codigo;
        do {
            codigo = String.format("%010d", azar.nextLong(10_000_000_000L));
        } while (referenciaPorCodigo.putIfAbsent(codigo, referencia) != null);
        porReferencia.put(referencia, new Orden(referencia, codigo, monto, venceEn, null));
        return Optional.of(codigo);
    }

    @Override
    public Optional<EstadoPago> consultarEstado(String referencia) {
        if (!disponible) return Optional.empty();
        var orden = porReferencia.get(referencia);
        if (orden == null || !orden.pagada()) return Optional.of(EstadoPago.SIN_PAGO);
        return Optional.of(new EstadoPago(true, orden.referenciaProveedor(), orden.monto()));
    }

    /** El cliente paga en un agente: la red registra el depósito con su propia referencia. */
    public Optional<Orden> pagar(String codigo) {
        var referencia = referenciaPorCodigo.get(codigo == null ? "" : codigo.strip());
        if (referencia == null) return Optional.empty();
        return Optional.of(porReferencia.computeIfPresent(referencia, (r, orden) -> orden.pagada() ? orden
                : new Orden(r, orden.codigo(), orden.monto(), orden.venceEn(),
                "RED-" + UUID.randomUUID().toString().substring(0, 18))));
    }
}
