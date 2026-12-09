package com.projects.kapikua_api.credito.controller;

import com.projects.kapikua_api.credito.dto.PrestamoParaAsistente;
import com.projects.kapikua_api.credito.service.ConsultaCreditoService;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** API interna de créditos para asistente-service (ADR-22). X-Internal-Token; el gateway no la expone. */
@RestController
class CreditoInternoController {
    /** {@code prestamo} es nulo si el cliente no tiene un préstamo vigente o en mora. */
    record PrestamoActivo(PrestamoParaAsistente prestamo) {}

    private final ConsultaCreditoService consultar;

    CreditoInternoController(ConsultaCreditoService consultar) {
        this.consultar = consultar;
    }

    /** El asistente envía el usuarioId del JWT de la sesión. */
    @GetMapping("/internal/creditos/usuarios/{usuarioId}/prestamo")
    PrestamoActivo prestamo(@PathVariable Long usuarioId) {
        return new PrestamoActivo(consultar.prestamoParaAsistente(new UsuarioId(usuarioId)).orElse(null));
    }
}
