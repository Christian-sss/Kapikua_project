package com.projects.kapikua_api.administracion;

import com.projects.kapikua_api.cumplimiento.repository.AlertaRepository;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reportes del Administrador. Ya no hacen SQL entre esquemas: cada servicio entrega los datos de sus tablas en
 * {@code GET /internal/reportes/{tipo}}. Clientes y transacciones los da billetera-service; créditos y cobranza, el
 * monolito (mientras créditos siga en él). El de conciliación une las recargas y retiros que entrega billetera con las
 * alertas de conciliación de la base de este servicio.
 */
@Service
public class ReportesConsulta {
    public static final int MAX_FILAS = 300;
    public static final int MAX_FILAS_DESCARGA = 10_000;

    public record Indicador(String etiqueta, String valor) {}

    public record Reporte<T>(List<T> filas, boolean truncado, List<Indicador> indicadores, List<Grafico> graficos) {
        public boolean vacio() { return filas.isEmpty(); }
    }

    public record FilaCliente(String dni, String nombre, String negocio, String celular, OffsetDateTime registro,
                              Integer nivel, Dinero saldo, String estadoBilletera, boolean activo) {}

    public record FilaTransaccion(Long id, OffsetDateTime fecha, String tipo, Dinero monto, String origen, String destino) {}

    public record FilaCredito(Long id, String codigo, String dni, String nombre, Dinero monto, BigDecimal tea, int cuotas,
                              String estado, OffsetDateTime desembolso, Dinero porCobrar) {}

    /** CU-19: una recarga o un retiro del período con el resultado de su conciliación. */
    public record FilaConciliacion(String operacion, Long id, OffsetDateTime fecha, String dni, Dinero monto,
                                   String referencia, String referenciaExterna, String estado, String resultado,
                                   String diferencia) {}

    public record FilaCuota(Long prestamoId, String dni, int numero, LocalDate vencimiento, Dinero total, Dinero pagado,
                            Dinero moratorio, String estado, LocalDate fechaPago, long diasAtraso) {}

    /** Lo que billetera entrega de cada recarga o retiro; el resultado de la conciliación se calcula aquí. */
    record OperacionExterna(String operacion, Long id, OffsetDateTime fecha, String dni, Dinero monto, String referencia,
                            String referenciaExterna, String estado, boolean abierta, String prefijo) {}

    private final ClienteInterno billetera;
    private final ClienteInterno monolito;
    private final AlertaRepository alertas;
    private final Clock clock;

    public ReportesConsulta(@Qualifier("billeteraLento") ClienteInterno billetera,
                            @Qualifier("monolitoLento") ClienteInterno monolito, AlertaRepository alertas, Clock clock) {
        this.billetera = billetera;
        this.monolito = monolito;
        this.alertas = alertas;
        this.clock = clock;
    }

    public Reporte<FilaCliente> clientes(Periodo p, String estado) {
        return clientes(p, estado, MAX_FILAS);
    }

    public Reporte<FilaCliente> clientes(Periodo p, String estado, int limite) {
        return remoto(billetera, "clientes", p, estado, limite, new ParameterizedTypeReference<>() {});
    }

    public Reporte<FilaTransaccion> transacciones(Periodo p, String tipo) {
        return transacciones(p, tipo, MAX_FILAS);
    }

    public Reporte<FilaTransaccion> transacciones(Periodo p, String tipo, int limite) {
        return remoto(billetera, "transacciones", p, tipo, limite, new ParameterizedTypeReference<>() {});
    }

    public Reporte<FilaCredito> creditos(Periodo p, String estado) {
        return creditos(p, estado, MAX_FILAS);
    }

    public Reporte<FilaCredito> creditos(Periodo p, String estado, int limite) {
        return remoto(monolito, "creditos", p, estado, limite, new ParameterizedTypeReference<>() {});
    }

    public Reporte<FilaCuota> cobranza(Periodo p, String estado) {
        return cobranza(p, estado, MAX_FILAS);
    }

    public Reporte<FilaCuota> cobranza(Periodo p, String estado, int limite) {
        return remoto(monolito, "cobranza", p, estado, limite, new ParameterizedTypeReference<>() {});
    }

    public Reporte<FilaConciliacion> conciliacion(Periodo p, String resultado) {
        return conciliacion(p, resultado, MAX_FILAS);
    }

    /**
     * CU-19: el resultado se calcula al consultar. Con diferencia, si la conciliación dejó una alerta CONCILIACION con
     * la referencia de la operación; pendiente, si aún no tiene estado final; conciliada, en otro caso.
     */
    public Reporte<FilaConciliacion> conciliacion(Periodo p, String resultado, int limite) {
        var diferencias = alertas.diferenciasConciliacion();
        var filas = operacionesExternas(p).stream()
                .map(o -> fila(o, diferencias))
                .filter(f -> resultado == null || f.resultado().equals(resultado))
                .sorted(Comparator.comparing(FilaConciliacion::fecha).thenComparing(FilaConciliacion::id).reversed())
                .toList();

        var recargado = suma(filas, "RECARGA", "CONFIRMADA");
        var retirado = suma(filas, "RETIRO", "COMPLETADO");
        var conDiferencia = filas.stream().filter(f -> f.resultado().equals("CON_DIFERENCIA")).count();
        var pendientes = filas.stream().filter(f -> f.resultado().equals("PENDIENTE")).count();
        var indicadores = List.of(
                new Indicador("Operaciones externas", String.valueOf(filas.size())),
                new Indicador("Recargado (confirmado)", recargado.toString()),
                new Indicador("Retirado (completado)", retirado.toString()),
                new Indicador("Con diferencia", String.valueOf(conDiferencia)),
                new Indicador("Pendientes", String.valueOf(pendientes)));
        var graficos = List.of(
                Grafico.de("Operaciones por resultado", ordenado(filas, FilaConciliacion::resultado, f -> BigDecimal.ONE), cantidad()),
                Grafico.de("Monto por operación y estado",
                        ordenado(filas, f -> f.operacion() + " " + f.estado(), f -> f.monto().valor()), montos()));
        var truncado = filas.size() > limite;
        return new Reporte<>(truncado ? filas.subList(0, limite) : filas, truncado, indicadores, graficos);
    }

    private <T> Reporte<T> remoto(ClienteInterno servicio, String tipo, Periodo p, String estado, int limite,
                                  ParameterizedTypeReference<Reporte<T>> forma) {
        var uri = "/internal/reportes/{tipo}?desde={desde}&hasta={hasta}&limite={limite}"
                + (estado == null ? "" : "&estado={estado}");
        var resultado = estado == null
                ? servicio.get(uri, forma, tipo, p.desde(), p.hasta(), limite)
                : servicio.get(uri, forma, tipo, p.desde(), p.hasta(), limite, estado);
        return requerir(resultado);
    }

    private List<OperacionExterna> operacionesExternas(Periodo p) {
        return requerir(billetera.get("/internal/reportes/conciliacion?desde={desde}&hasta={hasta}",
                new ParameterizedTypeReference<List<OperacionExterna>>() {}, p.desde(), p.hasta()));
    }

    private static <T> T requerir(Result<T, ErrorInterno> resultado) {
        return switch (resultado) {
            case Result.Ok<T, ErrorInterno> ok -> ok.valor();
            case Result.Err<T, ErrorInterno> err -> throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudieron consultar los datos del reporte: " + err.error().mensaje());
        };
    }

    private static FilaConciliacion fila(OperacionExterna o, List<AlertaRepository.DiferenciaRegistrada> diferencias) {
        var diferencia = diferencias.stream().filter(d -> d.referencia().startsWith(o.prefijo()))
                .map(AlertaRepository.DiferenciaRegistrada::detalle).findFirst().orElse(null);
        var resultado = diferencia != null ? "CON_DIFERENCIA" : o.abierta() ? "PENDIENTE" : "CONCILIADA";
        return new FilaConciliacion(o.operacion(), o.id(), o.fecha(), o.dni(), o.monto(), o.referencia(),
                o.referenciaExterna(), o.estado(), resultado, diferencia);
    }

    private static Dinero suma(List<FilaConciliacion> filas, String operacion, String estado) {
        return Dinero.de(filas.stream().filter(f -> f.operacion().equals(operacion) && f.estado().equals(estado))
                .map(f -> f.monto().valor()).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /** Suma por etiqueta, de mayor a menor (el orden de las barras del gráfico). */
    private static Map<String, BigDecimal> ordenado(List<FilaConciliacion> filas, Function<FilaConciliacion, String> etiqueta,
                                                    Function<FilaConciliacion, BigDecimal> valor) {
        var sumas = filas.stream().collect(Collectors.groupingBy(etiqueta, LinkedHashMap::new,
                Collectors.reducing(BigDecimal.ZERO, valor, BigDecimal::add)));
        var datos = new LinkedHashMap<String, BigDecimal>();
        sumas.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .forEach(e -> datos.put(e.getKey(), e.getValue()));
        return datos;
    }

    private static Function<BigDecimal, String> cantidad() {
        return v -> v.stripTrailingZeros().toPlainString();
    }

    private static Function<BigDecimal, String> montos() {
        return v -> Dinero.de(v).toString();
    }
}
