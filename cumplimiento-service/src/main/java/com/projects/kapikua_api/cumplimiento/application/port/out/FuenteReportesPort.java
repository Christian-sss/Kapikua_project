package com.projects.kapikua_api.cumplimiento.application.port.out;

import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCliente;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCredito;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCuota;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaTransaccion;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.Reporte;
import com.projects.kapikua_api.cumplimiento.application.port.in.Periodo;
import com.projects.kapikua_api.shared.Dinero;

import java.time.OffsetDateTime;
import java.util.List;

/** De dónde salen los datos de los reportes: cada servicio entrega los de sus tablas. */
public interface FuenteReportesPort {
    Reporte<FilaCliente> clientes(Periodo p, String estado, int limite);

    Reporte<FilaTransaccion> transacciones(Periodo p, String tipo, int limite);

    Reporte<FilaCredito> creditos(Periodo p, String estado, int limite);

    Reporte<FilaCuota> cobranza(Periodo p, String estado, int limite);

    /** Recargas y retiros del período, para el reporte de conciliación. */
    List<OperacionExterna> operacionesExternas(Periodo p);

    /** Lo que billetera entrega de cada recarga o retiro; el resultado de la conciliación se calcula en el servicio. */
    record OperacionExterna(String operacion, Long id, OffsetDateTime fecha, String dni, Dinero monto, String referencia,
                            String referenciaExterna, String estado, boolean abierta, String prefijo) {}
}
