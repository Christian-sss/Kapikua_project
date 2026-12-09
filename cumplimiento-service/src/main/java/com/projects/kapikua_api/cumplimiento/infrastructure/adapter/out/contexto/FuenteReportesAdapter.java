package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCliente;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCredito;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaCuota;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.FilaTransaccion;
import com.projects.kapikua_api.cumplimiento.application.port.in.GenerarReporteUseCase.Reporte;
import com.projects.kapikua_api.cumplimiento.application.port.in.Periodo;
import com.projects.kapikua_api.cumplimiento.application.port.out.FuenteReportesPort;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Datos de los reportes: cada servicio entrega los de sus tablas en {@code GET /internal/reportes/{tipo}}. Clientes y
 * transacciones los da billetera-service; créditos y cobranza, credito-service. Si el otro servicio no responde, la
 * página del reporte recibe un 503 con el motivo.
 */
@Component
class FuenteReportesAdapter implements FuenteReportesPort {
    private final ClienteInterno billetera;
    private final ClienteInterno credito;

    FuenteReportesAdapter(@Qualifier("billeteraLento") ClienteInterno billetera,
                          @Qualifier("creditoLento") ClienteInterno credito) {
        this.billetera = billetera;
        this.credito = credito;
    }

    @Override
    public Reporte<FilaCliente> clientes(Periodo p, String estado, int limite) {
        return remoto(billetera, "clientes", p, estado, limite, new ParameterizedTypeReference<>() {});
    }

    @Override
    public Reporte<FilaTransaccion> transacciones(Periodo p, String tipo, int limite) {
        return remoto(billetera, "transacciones", p, tipo, limite, new ParameterizedTypeReference<>() {});
    }

    @Override
    public Reporte<FilaCredito> creditos(Periodo p, String estado, int limite) {
        return remoto(credito, "creditos", p, estado, limite, new ParameterizedTypeReference<>() {});
    }

    @Override
    public Reporte<FilaCuota> cobranza(Periodo p, String estado, int limite) {
        return remoto(credito, "cobranza", p, estado, limite, new ParameterizedTypeReference<>() {});
    }

    @Override
    public List<OperacionExterna> operacionesExternas(Periodo p) {
        return requerir(billetera.get("/internal/reportes/conciliacion?desde={desde}&hasta={hasta}",
                new ParameterizedTypeReference<List<OperacionExterna>>() {}, p.desde(), p.hasta()));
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

    private static <T> T requerir(Result<T, ErrorInterno> resultado) {
        return switch (resultado) {
            case Result.Ok<T, ErrorInterno> ok -> ok.valor();
            case Result.Err<T, ErrorInterno> err -> throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudieron consultar los datos del reporte: " + err.error().mensaje());
        };
    }
}
