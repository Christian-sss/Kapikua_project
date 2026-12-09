package com.projects.kapikua_api.cumplimiento.application.service;

import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase;
import com.projects.kapikua_api.cumplimiento.application.port.in.Grafico;
import com.projects.kapikua_api.cumplimiento.application.port.in.Periodo;
import com.projects.kapikua_api.cumplimiento.application.port.out.AlertaRepositoryPort;
import com.projects.kapikua_api.cumplimiento.application.port.out.FuenteReportesPort;
import com.projects.kapikua_api.cumplimiento.application.port.out.GeneradorExcelPort;
import com.projects.kapikua_api.cumplimiento.domain.model.TipoReporte;
import com.projects.kapikua_api.shared.Dinero;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reportes del Administrador. Cada servicio entrega los datos de sus tablas ({@link FuenteReportesPort}); el de
 * conciliación une las recargas y retiros de billetera con las alertas de conciliación de este servicio.
 */
@Service
public class ReporteService implements GenerarReporteUseCase {
    private final FuenteReportesPort fuente;
    private final AlertaRepositoryPort alertas;
    private final GeneradorExcelPort generador;
    private final Clock clock;

    public ReporteService(FuenteReportesPort fuente, AlertaRepositoryPort alertas, GeneradorExcelPort generador, Clock clock) {
        this.fuente = fuente;
        this.alertas = alertas;
        this.generador = generador;
        this.clock = clock;
    }

    @Override
    public Reporte<FilaCliente> clientes(Periodo p, String estado) {
        return fuente.clientes(p, estado, MAX_FILAS);
    }

    @Override
    public Reporte<FilaTransaccion> transacciones(Periodo p, String tipo) {
        return fuente.transacciones(p, tipo, MAX_FILAS);
    }

    @Override
    public Reporte<FilaCredito> creditos(Periodo p, String estado) {
        return fuente.creditos(p, estado, MAX_FILAS);
    }

    @Override
    public Reporte<FilaCuota> cobranza(Periodo p, String estado) {
        return fuente.cobranza(p, estado, MAX_FILAS);
    }

    @Override
    public Reporte<FilaConciliacion> conciliacion(Periodo p, String resultado) {
        return conciliacion(p, resultado, MAX_FILAS);
    }

    @Override
    public ArchivoReporte excel(TipoReporte tipo, Periodo periodo, String filtro) {
        var ahora = LocalDateTime.now(clock);
        int limite = MAX_FILAS_DESCARGA;
        byte[] archivo = switch (tipo) {
            case CLIENTES -> generador.clientes(periodo, filtro, fuente.clientes(periodo, filtro, limite), ahora);
            case TRANSACCIONES -> generador.transacciones(periodo, filtro, fuente.transacciones(periodo, filtro, limite), ahora);
            case CREDITOS -> generador.creditos(periodo, filtro, fuente.creditos(periodo, filtro, limite), ahora);
            case COBRANZA -> generador.cobranza(periodo, filtro, fuente.cobranza(periodo, filtro, limite), ahora);
            case CONCILIACION -> generador.conciliacion(periodo, filtro, conciliacion(periodo, filtro, limite), ahora);
        };
        return new ArchivoReporte(generador.nombreArchivo(tipo, periodo), archivo);
    }

    /**
     * CU-19: el resultado se calcula al consultar. Con diferencia, si la conciliación dejó una alerta CONCILIACION con
     * la referencia de la operación; pendiente, si aún no tiene estado final; conciliada, en otro caso.
     */
    private Reporte<FilaConciliacion> conciliacion(Periodo p, String resultado, int limite) {
        var diferencias = alertas.diferenciasConciliacion();
        var filas = fuente.operacionesExternas(p).stream()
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

    private static FilaConciliacion fila(FuenteReportesPort.OperacionExterna o, List<AlertaRepositoryPort.DiferenciaRegistrada> diferencias) {
        var diferencia = diferencias.stream().filter(d -> d.referencia().startsWith(o.prefijo()))
                .map(AlertaRepositoryPort.DiferenciaRegistrada::detalle).findFirst().orElse(null);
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
