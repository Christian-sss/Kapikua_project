package com.projects.kapikua_api.cumplimiento.application.service;

import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCliente;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.Reporte;
import com.projects.kapikua_api.cumplimiento.application.port.in.Periodo;
import com.projects.kapikua_api.cumplimiento.application.port.out.AlertaRepositoryPort;
import com.projects.kapikua_api.cumplimiento.application.port.out.AlertaRepositoryPort.DiferenciaRegistrada;
import com.projects.kapikua_api.cumplimiento.application.port.out.FuenteReportesPort;
import com.projects.kapikua_api.cumplimiento.application.port.out.FuenteReportesPort.OperacionExterna;
import com.projects.kapikua_api.cumplimiento.application.port.out.GeneradorExcelPort;
import com.projects.kapikua_api.cumplimiento.domain.model.TipoReporte;
import com.projects.kapikua_api.shared.Dinero;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El caso de uso de reportes con sus puertos de salida simulados: de dónde pide los datos y cómo calcula la conciliación. */
class ReporteServiceTest {
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private final FuenteReportesPort fuente = mock(FuenteReportesPort.class);
    private final AlertaRepositoryPort alertas = mock(AlertaRepositoryPort.class);
    private final GeneradorExcelPort generador = mock(GeneradorExcelPort.class);
    private final Periodo mes = Periodo.de(null, null, LocalDate.of(2026, 12, 6));
    private ReporteService servicio;

    @BeforeEach
    void preparar() {
        servicio = new ReporteService(fuente, alertas, generador, Clock.system(LIMA));
    }

    private static Reporte<FilaCliente> vacio() {
        return new Reporte<>(List.of(), false, List.of(), List.of());
    }

    private static OperacionExterna operacion(Long id, String tipo, String estado, boolean abierta, String prefijo, String monto) {
        return new OperacionExterna(tipo, id, OffsetDateTime.parse("2026-12-05T10:00:00-05:00").plusMinutes(id), "****5678",
                Dinero.de(monto), prefijo + id, null, estado, abierta, prefijo + id);
    }

    @Test
    void laPaginaPideLasPrimeras300FilasACadaFuente() {
        when(fuente.clientes(any(), any(), anyInt())).thenReturn(vacio());

        assertThat(servicio.clientes(mes, "ACTIVA").vacio()).isTrue();

        verify(fuente).clientes(mes, "ACTIVA", 300);
    }

    @Test
    void laConciliacionMarcaConDiferenciaPendienteOConciliada() {
        when(fuente.operacionesExternas(mes)).thenReturn(List.of(
                operacion(1L, "RECARGA", "CONFIRMADA", false, "REC-", "100.00"),
                operacion(2L, "RECARGA", "CONFIRMADA", false, "REC-", "50.00"),
                operacion(3L, "RETIRO", "SOLICITADO", true, "RET-", "30.00")));
        when(alertas.diferenciasConciliacion()).thenReturn(List.of(new DiferenciaRegistrada("REC-2", "Monto distinto")));

        var reporte = servicio.conciliacion(mes, null);

        assertThat(reporte.filas()).extracting(f -> f.id() + ":" + f.resultado())
                .containsExactly("3:PENDIENTE", "2:CON_DIFERENCIA", "1:CONCILIADA");
        assertThat(reporte.indicadores()).extracting(i -> i.etiqueta() + "=" + i.valor())
                .contains("Operaciones externas=3", "Con diferencia=1", "Pendientes=1");
        assertThat(servicio.conciliacion(mes, "CON_DIFERENCIA").filas()).extracting(f -> f.diferencia())
                .containsExactly("Monto distinto");
    }

    @Test
    void elExcelPideHastaDiezMilFilasYTomaElNombreDelGenerador() {
        var generado = new byte[]{1, 2, 3};
        when(fuente.clientes(any(), any(), anyInt())).thenReturn(vacio());
        when(generador.clientes(eq(mes), eq("ACTIVA"), any(), any(LocalDateTime.class))).thenReturn(generado);
        when(generador.nombreArchivo(TipoReporte.CLIENTES, mes)).thenReturn("kapikua-clientes-2026-12.xlsx");

        var archivo = servicio.excel(TipoReporte.CLIENTES, mes, "ACTIVA");

        verify(fuente).clientes(mes, "ACTIVA", 10_000);
        assertThat(archivo.nombre()).isEqualTo("kapikua-clientes-2026-12.xlsx");
        assertThat(archivo.contenido()).isEqualTo(generado);
    }
}
