package com.projects.kapikua_api.billetera.infrastructure.adapter.out.canal;

import com.projects.kapikua_api.billetera.application.port.out.CanalRetiro;
import com.projects.kapikua_api.billetera.domain.model.Cci;
import com.projects.kapikua_api.shared.Dinero;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Banco simulado (ADR-01). Valida el titular por DNI (un CCI que termina con el sufijo configurado simula una cuenta
 * de otra persona), recibe órdenes sin duplicarlas por referencia y las deja pendientes hasta que el simulador del
 * banco las confirma o rechaza. Con kapikua.canal-retiro.disponible=false simula que el banco no responde.
 */
@Component
public class CanalRetiroSimulado implements CanalRetiro {
    private static final Map<String, String> BANCOS = Map.of("002", "BCP", "003", "Interbank", "009", "Scotiabank",
            "011", "BBVA", "018", "Banco de la Nación", "038", "BanBif");

    public record OrdenRecibida(String referencia, String referenciaBanco, Cci cci, Dinero monto, Instant recibida,
                                String estado, String motivo) {
        OrdenRecibida con(String estado, String motivo) {
            return new OrdenRecibida(referencia, referenciaBanco, cci, monto, recibida, estado, motivo);
        }

        public boolean pendiente() {
            return "RECIBIDA".equals(estado);
        }
    }

    private final Map<String, OrdenRecibida> ordenes = new ConcurrentHashMap<>();
    private final String sufijoTitularDistinto;
    private volatile boolean disponible;
    private volatile String rechazarConMotivo;

    public CanalRetiroSimulado(@Value("${kapikua.canal-retiro.disponible:true}") boolean disponible,
                               @Value("${kapikua.canal-retiro.sufijo-titular-distinto:9999}") String sufijo) {
        this.disponible = disponible;
        this.sufijoTitularDistinto = sufijo;
    }

    public void simularDisponibilidad(boolean disponible) {
        this.disponible = disponible;
    }

    /** Con un motivo, el banco rechaza en el acto las órdenes nuevas; con null, las recibe. */
    public void simularRechazoInmediato(String motivo) {
        this.rechazarConMotivo = motivo;
    }

    @Override
    public Optional<TitularCuenta> validarTitular(Cci cci, String dni) {
        if (!disponible) return Optional.empty();
        var coincide = !cci.numero().endsWith(sufijoTitularDistinto);
        return Optional.of(new TitularCuenta(coincide, banco(cci), coincide ? "Titular DNI " + enmascarar(dni) : "Otra persona"));
    }

    @Override
    public RespuestaOrden enviarOrden(OrdenRetiro orden) {
        if (!disponible) return new RespuestaOrden.SinRespuesta("El banco no respondió");
        var motivo = rechazarConMotivo;
        if (motivo != null) return new RespuestaOrden.Rechazada(motivo);
        var recibida = ordenes.computeIfAbsent(orden.referencia(), r -> new OrdenRecibida(r,
                "BCO-" + UUID.randomUUID().toString().substring(0, 18), orden.cci(), orden.monto(), Instant.now(),
                "RECIBIDA", null));
        return new RespuestaOrden.Aceptada(recibida.referenciaBanco());
    }

    @Override
    public Optional<EstadoEnBanco> consultarEstado(String referencia) {
        if (!disponible) return Optional.empty();
        var o = ordenes.get(referencia);
        if (o == null) return Optional.of(EstadoEnBanco.DESCONOCIDA);
        return Optional.of(new EstadoEnBanco(true, "COMPLETADA".equals(o.estado()), "RECHAZADA".equals(o.estado()),
                o.referenciaBanco(), o.motivo()));
    }

    /** Para el simulador del banco: las órdenes recibidas, de la más reciente a la más antigua. */
    public List<OrdenRecibida> ordenes() {
        return ordenes.values().stream().sorted(Comparator.comparing(OrdenRecibida::recibida).reversed()).toList();
    }

    /** El banco resuelve la orden; devuelve la orden ya resuelta o vacío si no existe. */
    public Optional<OrdenRecibida> resolver(String referencia, boolean completar, String motivo) {
        return Optional.ofNullable(ordenes.computeIfPresent(referencia, (r, o) -> !o.pendiente() ? o
                : o.con(completar ? "COMPLETADA" : "RECHAZADA", completar ? null : motivo)));
    }

    private static String banco(Cci cci) {
        return BANCOS.getOrDefault(cci.codigoBanco(), "Banco " + cci.codigoBanco());
    }

    private static String enmascarar(String dni) {
        return dni == null || dni.length() < 3 ? "***" : "*****" + dni.substring(dni.length() - 3);
    }
}
