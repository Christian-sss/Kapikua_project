package com.projects.kapikua_api.asistente.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.asistente.application.port.out.DatosClienteConsulta;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.DatosCuenta;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Consultas a billetera, créditos y evaluación con el token de solo lectura del asistente: solo GET, y solo las rutas
 * de la lista blanca de cada servicio (ADR-22). Cualquier otra llamada respondería 403.
 */
@Component
class DatosClienteAdapter implements DatosClienteConsulta {
    private static final Logger log = LoggerFactory.getLogger(DatosClienteAdapter.class);

    record ResumenBilletera(BigDecimal saldo, BigDecimal saldoApartado, BigDecimal saldoDisponible,
                            BigDecimal topePorOperacion, List<MovimientoBilletera> movimientos) {}

    record MovimientoBilletera(String tipo, String descripcion, BigDecimal monto, OffsetDateTime fecha) {}

    record PrestamoActivo(PrestamoCredito prestamo) {}

    record PrestamoCredito(String estado, BigDecimal capitalPendiente, int cuotasVencidas, BigDecimal vencido,
                           List<CuotaCredito> cuotas) {}

    record CuotaCredito(int numero, LocalDate vencimiento, BigDecimal total, BigDecimal pendiente, String estado) {}

    record NivelEvaluacion(int nivel, int nivelMaximo, int cuotasMinimas, int maxCuotas, BigDecimal tea, boolean bloqueado) {}

    private final ClienteInterno billetera;
    private final ClienteInterno credito;
    private final ClienteInterno evaluacion;

    DatosClienteAdapter(@Value("${kapikua.billetera.url}") String urlBilletera,
                        @Value("${kapikua.credito.url}") String urlCredito,
                        @Value("${kapikua.evaluacion.url}") String urlEvaluacion,
                        @Value("${kapikua.interno.token-asistente:}") String tokenAsistente) {
        if (tokenAsistente == null || tokenAsistente.isBlank()) {
            throw new IllegalStateException("KAPIKUA_TOKEN_ASISTENTE es obligatorio para consultar a los demás servicios");
        }
        this.billetera = new ClienteInterno(urlBilletera, tokenAsistente);
        this.credito = new ClienteInterno(urlCredito, tokenAsistente);
        this.evaluacion = new ClienteInterno(urlEvaluacion, tokenAsistente);
    }

    @Override
    public Result<DatosCuenta.Billetera, ErrorAsistente> billetera(UsuarioId usuarioId) {
        return traducir("billetera", billetera.get("/internal/billeteras/usuarios/{id}/resumen", ResumenBilletera.class,
                usuarioId.valor())).map(r -> new DatosCuenta.Billetera(r.saldo(), r.saldoApartado(), r.saldoDisponible(),
                r.topePorOperacion(), r.movimientos() == null ? List.of() : r.movimientos().stream()
                .map(m -> new DatosCuenta.Movimiento(m.tipo(), m.descripcion(), m.monto(), m.fecha())).toList()));
    }

    @Override
    public Result<Optional<DatosCuenta.Prestamo>, ErrorAsistente> prestamo(UsuarioId usuarioId) {
        return traducir("credito", credito.get("/internal/creditos/usuarios/{id}/prestamo", PrestamoActivo.class,
                usuarioId.valor())).map(r -> Optional.ofNullable(r.prestamo()).map(p -> new DatosCuenta.Prestamo(
                p.estado(), p.capitalPendiente(), p.cuotasVencidas(), p.vencido(), p.cuotas() == null ? List.of()
                : p.cuotas().stream().map(c -> new DatosCuenta.Cuota(c.numero(), c.vencimiento(), c.total(),
                c.pendiente(), c.estado())).toList())));
    }

    @Override
    public Result<DatosCuenta.Nivel, ErrorAsistente> nivel(UsuarioId usuarioId) {
        return traducir("evaluacion", evaluacion.get("/internal/clientes/{id}/nivel", NivelEvaluacion.class, usuarioId.valor()))
                .map(n -> new DatosCuenta.Nivel(n.nivel(), n.nivelMaximo(), n.cuotasMinimas(), n.maxCuotas(), n.tea(),
                        n.bloqueado()));
    }

    /** Un 4xx o una caída se ven igual para el cliente: no hay datos ahora. El registro no lleva datos del cliente. */
    private static <T> Result<T, ErrorAsistente> traducir(String servicio, Result<T, ErrorInterno> resultado) {
        return switch (resultado) {
            case Result.Ok<T, ErrorInterno> ok when ok.valor() != null -> Result.ok(ok.valor());
            case Result.Ok<T, ErrorInterno> ok -> Result.err(new ErrorAsistente.DatosNoDisponibles());
            case Result.Err<T, ErrorInterno> err -> {
                log.warn("asistente.consulta servicio={} estado={}", servicio, err.error().estado());
                yield Result.err(new ErrorAsistente.DatosNoDisponibles());
            }
        };
    }
}
