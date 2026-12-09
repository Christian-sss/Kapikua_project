package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.out.externo;

import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCliente;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaConciliacion;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCredito;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCuota;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaTransaccion;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.Reporte;
import com.projects.kapikua_api.cumplimiento.application.port.in.Periodo;
import com.projects.kapikua_api.cumplimiento.application.port.out.GeneradorExcelPort;
import com.projects.kapikua_api.cumplimiento.domain.model.TipoReporte;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
class ReporteExcelAdapter implements GeneradorExcelPort {
    @Override
    public byte[] clientes(Periodo periodo, String filtro, Reporte<FilaCliente> reporte, LocalDateTime generado) {
        return ReporteExcel.generar(TipoReporte.CLIENTES, periodo, filtro, reporte, ReporteExcel.CLIENTES, generado);
    }

    @Override
    public byte[] transacciones(Periodo periodo, String filtro, Reporte<FilaTransaccion> reporte, LocalDateTime generado) {
        return ReporteExcel.generar(TipoReporte.TRANSACCIONES, periodo, filtro, reporte, ReporteExcel.TRANSACCIONES, generado);
    }

    @Override
    public byte[] creditos(Periodo periodo, String filtro, Reporte<FilaCredito> reporte, LocalDateTime generado) {
        return ReporteExcel.generar(TipoReporte.CREDITOS, periodo, filtro, reporte, ReporteExcel.CREDITOS, generado);
    }

    @Override
    public byte[] cobranza(Periodo periodo, String filtro, Reporte<FilaCuota> reporte, LocalDateTime generado) {
        return ReporteExcel.generar(TipoReporte.COBRANZA, periodo, filtro, reporte, ReporteExcel.COBRANZA, generado);
    }

    @Override
    public byte[] conciliacion(Periodo periodo, String filtro, Reporte<FilaConciliacion> reporte, LocalDateTime generado) {
        return ReporteExcel.generar(TipoReporte.CONCILIACION, periodo, filtro, reporte, ReporteExcel.CONCILIACION, generado);
    }

    @Override
    public String nombreArchivo(TipoReporte tipo, Periodo periodo) {
        return ReporteExcel.nombreArchivo(tipo, periodo);
    }
}
