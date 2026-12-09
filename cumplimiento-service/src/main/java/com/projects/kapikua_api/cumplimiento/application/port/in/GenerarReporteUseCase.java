package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.cumplimiento.domain.model.TipoReporte;
import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Reportes del Administrador. Cada servicio entrega los datos de sus tablas: clientes y transacciones, billetera;
 * créditos y cobranza, crédito. El de conciliación une las recargas y retiros de billetera con las alertas de
 * conciliación de este servicio.
 */
public interface GenerarReporteUseCase {
    int MAX_FILAS = 300;
    int MAX_FILAS_DESCARGA = 10_000;

    record Indicador(String etiqueta, String valor) {}

    record Reporte<T>(List<T> filas, boolean truncado, List<Indicador> indicadores, List<Grafico> graficos) {
        public boolean vacio() { return filas.isEmpty(); }
    }

    record FilaCliente(String dni, String nombre, String negocio, String celular, OffsetDateTime registro,
                       Integer nivel, Dinero saldo, String estadoBilletera, boolean activo) {}

    record FilaTransaccion(Long id, OffsetDateTime fecha, String tipo, Dinero monto, String origen, String destino) {}

    record FilaCredito(Long id, String codigo, String dni, String nombre, Dinero monto, BigDecimal tea, int cuotas,
                       String estado, OffsetDateTime desembolso, Dinero porCobrar) {}

    /** CU-19: una recarga o un retiro del período con el resultado de su conciliación. */
    record FilaConciliacion(String operacion, Long id, OffsetDateTime fecha, String dni, Dinero monto,
                            String referencia, String referenciaExterna, String estado, String resultado,
                            String diferencia) {}

    record FilaCuota(Long prestamoId, String dni, int numero, LocalDate vencimiento, Dinero total, Dinero pagado,
                     Dinero moratorio, String estado, LocalDate fechaPago, long diasAtraso) {}

    /** El Excel de un reporte, listo para descargar. */
    record ArchivoReporte(String nombre, byte[] contenido) {}

    Reporte<FilaCliente> clientes(Periodo p, String estado);

    Reporte<FilaTransaccion> transacciones(Periodo p, String tipo);

    Reporte<FilaCredito> creditos(Periodo p, String estado);

    Reporte<FilaCuota> cobranza(Periodo p, String estado);

    /** CU-19: el resultado (CONCILIADA, CON_DIFERENCIA o PENDIENTE) se calcula al consultar. */
    Reporte<FilaConciliacion> conciliacion(Periodo p, String resultado);

    /** El reporte completo (hasta {@link #MAX_FILAS_DESCARGA} filas) como Excel. */
    ArchivoReporte excel(TipoReporte tipo, Periodo periodo, String filtro);
}
