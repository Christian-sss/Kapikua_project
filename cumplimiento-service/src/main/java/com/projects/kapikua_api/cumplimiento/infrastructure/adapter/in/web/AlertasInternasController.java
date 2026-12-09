package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.in.web;

import com.projects.kapikua_api.cumplimiento.domain.model.ReglaAlerta;
import com.projects.kapikua_api.cumplimiento.application.port.in.RegistrarAlertaUseCase;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Map;

/** API interna: otro servicio puede crear una alerta directa sin esperar un evento (X-Internal-Token). */
@RestController
@RequestMapping("/internal/alertas")
class AlertasInternasController {
    private final RegistrarAlertaUseCase alertas;
    private final Clock clock;

    AlertasInternasController(RegistrarAlertaUseCase alertas, Clock clock) {
        this.alertas = alertas;
        this.clock = clock;
    }

    /**
     * Alerta de conciliación (CU-19) identificada por su referencia ({@code regla} se puede omitir: es CONCILIACION).
     * Es idempotente: repetir la llamada con la misma
     * referencia no crea otra alerta y responde {@code creada=false}.
     */
    record NuevaAlerta(Long billeteraId, String referencia, String regla, String detalle, OffsetDateTime fecha) {}

    @PostMapping
    ResponseEntity<?> crear(@RequestBody NuevaAlerta alerta) {
        if (alerta.billeteraId() == null || vacio(alerta.referencia()) || vacio(alerta.detalle())) {
            return ResponseEntity.badRequest().body("billeteraId, referencia y detalle son obligatorios");
        }
        if (alerta.regla() != null && !ReglaAlerta.CONCILIACION.name().equals(alerta.regla())) {
            return ResponseEntity.badRequest().body("Solo se admiten alertas CONCILIACION; las demás reglas las evalúa cumplimiento");
        }
        var fecha = alerta.fecha() != null ? alerta.fecha() : OffsetDateTime.now(clock);
        var creada = alertas.registrarDiferencia(new com.projects.kapikua_api.shared.evento.DiferenciaConciliacion(
                alerta.billeteraId(), alerta.referencia().strip(), alerta.detalle().strip(), fecha));
        return ResponseEntity.status(creada ? 201 : 200).body(Map.of("creada", creada));
    }

    private static boolean vacio(String texto) {
        return texto == null || texto.isBlank();
    }
}
