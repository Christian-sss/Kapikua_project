package com.projects.kapikua_api.identidad.infrastructure.adapter.in.web;

import com.projects.kapikua_api.identidad.application.port.in.ValidarCodigoUseCase;
import com.projects.kapikua_api.identidad.application.port.in.GenerarCodigoUseCase;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.CodigoError;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Códigos de un solo uso para billetera y créditos (X-Internal-Token; el gateway no los expone). */
@RestController
class OtpInternoController {
    record Generar(Long usuarioId, CodigoUnSoloUso.Proposito proposito, String detalle) {}

    record Validar(Long usuarioId, CodigoUnSoloUso.Proposito proposito, String detalle, String codigo) {}

    private final GenerarCodigoUseCase generador;
    private final ValidarCodigoUseCase validador;

    OtpInternoController(GenerarCodigoUseCase generador, ValidarCodigoUseCase validador) {
        this.generador = generador;
        this.validador = validador;
    }

    @PostMapping("/internal/otp")
    Map<String, String> generar(@RequestBody Generar cuerpo) {
        return Map.of("codigo", generador.generar(new UsuarioId(cuerpo.usuarioId()), cuerpo.proposito(), cuerpo.detalle()));
    }

    /** 204 si el código es correcto; 422 con {@code {"codigo": "CO-01"|"CO-02"}} si no (inválido o vencido). */
    @PostMapping("/internal/otp/validar")
    ResponseEntity<Map<String, String>> validar(@RequestBody Validar cuerpo) {
        return switch (validador.validar(new UsuarioId(cuerpo.usuarioId()), cuerpo.proposito(), cuerpo.detalle(), cuerpo.codigo())) {
            case Result.Ok<Void, CodigoError> ok -> ResponseEntity.noContent().build();
            case Result.Err<Void, CodigoError> err -> ResponseEntity.unprocessableEntity()
                    .body(Map.of("codigo", err.error().codigo(), "mensaje", err.error().mensaje()));
        };
    }
}
