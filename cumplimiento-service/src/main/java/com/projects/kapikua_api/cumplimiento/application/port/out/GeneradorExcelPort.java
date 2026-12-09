package com.projects.kapikua_api.cumplimiento.application.port.out;

import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCliente;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaConciliacion;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCredito;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCuota;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaTransaccion;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.Reporte;
import com.projects.kapikua_api.cumplimiento.application.port.in.Periodo;
import com.projects.kapikua_api.cumplimiento.domain.model.TipoReporte;

import java.time.LocalDateTime;

/** Escribe un reporte como hoja de cálculo (la librería de Excel queda detrás de este puerto). */
public interface GeneradorExcelPort {
    byte[] clientes(Periodo periodo, String filtro, Reporte<FilaCliente> reporte, LocalDateTime generado);

    byte[] transacciones(Periodo periodo, String filtro, Reporte<FilaTransaccion> reporte, LocalDateTime generado);

    byte[] creditos(Periodo periodo, String filtro, Reporte<FilaCredito> reporte, LocalDateTime generado);

    byte[] cobranza(Periodo periodo, String filtro, Reporte<FilaCuota> reporte, LocalDateTime generado);

    byte[] conciliacion(Periodo periodo, String filtro, Reporte<FilaConciliacion> reporte, LocalDateTime generado);

    String nombreArchivo(TipoReporte tipo, Periodo periodo);
}
