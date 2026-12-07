package com.projects.kapikua_api.evaluacion.infrastructure.adapter.in.web;

import com.projects.kapikua_api.evaluacion.application.port.in.ConsultarEvaluacionUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.EvaluarSolicitudUseCase;
import com.projects.kapikua_api.evaluacion.domain.error.ErrorEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.model.SolicitudCredito;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * API interna de evaluación para créditos (X-Internal-Token; el gateway no la expone): los mismos casos de uso
 * {@link EvaluarSolicitudUseCase} y {@link ConsultarEvaluacionUseCase}, por REST. Una regla de negocio que no se cumple
 * responde 422 con su mensaje en texto plano; créditos lo muestra tal cual, como antes.
 */
@RestController
class EvaluacionInternaController {
    record Peticion(Long usuarioId, SolicitudCredito solicitud) {}

    record PeticionAval(Long avalId) {}

    private final EvaluarSolicitudUseCase evaluar;
    private final ConsultarEvaluacionUseCase consultar;
    private final TransactionTemplate transaccion;

    EvaluacionInternaController(EvaluarSolicitudUseCase evaluar, ConsultarEvaluacionUseCase consultar,
                                TransactionTemplate transaccion) {
        this.evaluar = evaluar;
        this.consultar = consultar;
        this.transaccion = transaccion;
    }

    /** Evalúa la solicitud y guarda la evaluación junto con lo que cambie en el historial, en una sola transacción. */
    @PostMapping("/internal/evaluaciones")
    ResponseEntity<?> evaluar(@RequestBody Peticion peticion) {
        return respuesta(transaccion.execute(tx -> evaluar.evaluar(new UsuarioId(peticion.usuarioId()),
                peticion.solicitud())));
    }

    @GetMapping("/internal/evaluaciones/{id}")
    ResponseEntity<?> evaluacion(@PathVariable Long id) {
        return consultar.porId(id).<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/internal/clientes/{id}/nivel")
    ResponseEntity<?> nivel(@PathVariable Long id) {
        return respuesta(transaccion.execute(tx -> consultar.nivel(new UsuarioId(id))));
    }

    /**
     * Niveles de varios clientes de una vez ({@code ?ids=1,2,3}), para los reportes de administración: solo los que ya
     * tienen historial.
     */
    @GetMapping("/internal/clientes/niveles")
    Map<Long, Integer> niveles(@RequestParam List<Long> ids) {
        return consultar.niveles(ids.stream().map(UsuarioId::new).toList());
    }

    /** 204 si la persona califica como aval; 422 con el motivo si no. */
    @PostMapping("/internal/evaluaciones/aval")
    ResponseEntity<?> evaluarAval(@RequestBody PeticionAval peticion) {
        var resultado = transaccion.execute(tx -> evaluar.evaluarAval(new UsuarioId(peticion.avalId())));
        return resultado.esOk() ? ResponseEntity.noContent().build() : respuesta(resultado);
    }

    private static <T> ResponseEntity<?> respuesta(Result<T, ErrorEvaluacion> resultado) {
        return switch (resultado) {
            case Result.Ok<T, ErrorEvaluacion> ok -> ResponseEntity.ok(ok.valor());
            case Result.Err<T, ErrorEvaluacion> err -> ResponseEntity.unprocessableEntity()
                    .contentType(MediaType.TEXT_PLAIN).body(err.error().mensaje());
        };
    }
}
