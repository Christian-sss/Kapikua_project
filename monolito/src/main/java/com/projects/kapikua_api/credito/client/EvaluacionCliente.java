package com.projects.kapikua_api.credito.client;

import com.projects.kapikua_api.credito.dto.Destino;
import com.projects.kapikua_api.credito.dto.NivelCliente;
import com.projects.kapikua_api.credito.dto.ResultadoEvaluacion;
import com.projects.kapikua_api.credito.dto.SolicitudCredito;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Créditos pide la evaluación a evaluacion-service por REST interno: {@code POST /internal/evaluaciones},
 * {@code GET /internal/evaluaciones/{id}}, {@code GET /internal/clientes/{id}/nivel} y
 * {@code POST /internal/evaluaciones/aval}. Reemplaza a los casos de uso de evaluación que antes se llamaban en el
 * mismo proceso. Una regla que no se cumple llega como 422 con su mensaje y se muestra tal cual.
 */
@Component
class EvaluacionCliente implements EvaluacionCrediticia {
    record Peticion(Long usuarioId, SolicitudCredito solicitud) {}

    private final ClienteInterno evaluacion;

    EvaluacionCliente(@Qualifier("evaluacion") ClienteInterno evaluacion) {
        this.evaluacion = evaluacion;
    }

    @Override
    public Result<ResultadoEvaluacion, ErrorCredito> evaluar(UsuarioId usuarioId, Dinero monto, int cuotas, Destino destino) {
        return evaluacion.post("/internal/evaluaciones",
                        new Peticion(usuarioId.valor(), new SolicitudCredito(monto, cuotas, destino)),
                        ResultadoEvaluacion.class)
                .mapErr(EvaluacionCliente::noSePudoEvaluar);
    }

    @Override
    public Result<Void, ErrorCredito> evaluarAval(UsuarioId avalId) {
        return evaluacion.post("/internal/evaluaciones/aval", Map.of("avalId", avalId.valor()), Void.class)
                .mapErr(e -> e.tipo() == ErrorInterno.Tipo.RECHAZADO
                        ? new ErrorCredito.AvalNoCalifica() : noSePudoEvaluar(e));
    }

    @Override
    public Optional<ResultadoEvaluacion> evaluacion(Long evaluacionId) {
        return switch (evaluacion.get("/internal/evaluaciones/{id}", ResultadoEvaluacion.class, evaluacionId)) {
            case Result.Ok<ResultadoEvaluacion, ErrorInterno> ok -> Optional.ofNullable(ok.valor());
            case Result.Err<ResultadoEvaluacion, ErrorInterno> err -> {
                if (err.error().estado() == 404) yield Optional.empty();
                throw new IllegalStateException("No se pudo leer la evaluación " + evaluacionId + ": "
                        + err.error().mensaje());
            }
        };
    }

    @Override
    public Result<NivelCliente, ErrorCredito> nivel(UsuarioId usuarioId) {
        return evaluacion.get("/internal/clientes/{id}/nivel", NivelCliente.class, usuarioId.valor())
                .mapErr(EvaluacionCliente::noSePudoEvaluar);
    }

    /** Con 422 el cuerpo es el mensaje de la regla; en cualquier otra falla se muestra el aviso de servicio no disponible. */
    private static ErrorCredito noSePudoEvaluar(ErrorInterno e) {
        var rechazo = e.tipo() == ErrorInterno.Tipo.RECHAZADO && e.detalle() != null && !e.detalle().isBlank();
        return new ErrorCredito.NoSePudoEvaluar(rechazo ? e.detalle() : e.mensaje());
    }
}
