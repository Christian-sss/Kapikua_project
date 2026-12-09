package com.projects.kapikua_api.asistente.infrastructure.adapter.in.web;

import com.projects.kapikua_api.asistente.application.port.in.LeerBorradorUseCase;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Billetera y créditos leen aquí el borrador para precargar su pantalla (X-Internal-Token con KAPIKUA_TOKEN_BORRADORES;
 * el gateway no expone /internal). Solo lectura: el borrador nunca es una operación confirmada. 404 si no existe, es
 * de otro cliente o venció.
 */
@RestController
class BorradoresInternosController {
    record BorradorLeido(String accion, BigDecimal monto, Integer cuotas, OffsetDateTime vence) {}

    private final LeerBorradorUseCase borradores;

    BorradoresInternosController(LeerBorradorUseCase borradores) {
        this.borradores = borradores;
    }

    @GetMapping("/internal/borradores/{id}")
    ResponseEntity<BorradorLeido> leer(@PathVariable String id, @RequestParam long usuarioId) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
        return borradores.leer(uuid, new UsuarioId(usuarioId))
                .map(b -> ResponseEntity.ok(new BorradorLeido(b.accion().name(), b.monto(), b.cuotas(), b.vence())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
