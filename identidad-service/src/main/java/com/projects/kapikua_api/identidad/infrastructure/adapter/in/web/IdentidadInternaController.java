package com.projects.kapikua_api.identidad.infrastructure.adapter.in.web;

import com.projects.kapikua_api.identidad.application.port.in.ConsultarUsuarioUseCase;
import com.projects.kapikua_api.shared.identidad.DatosIdentidad;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.ResumenUsuario;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** API interna de identidad para los demás servicios (X-Internal-Token; el gateway no la expone). */
@RestController
class IdentidadInternaController {
    private final ConsultarUsuarioUseCase identidad;

    IdentidadInternaController(ConsultarUsuarioUseCase identidad) {
        this.identidad = identidad;
    }

    /** Datos del usuario (incluido el DNI y su versión enmascarada): lo que hoy da {@code IdentidadService.porId}. */
    @GetMapping("/internal/usuarios/{id}")
    ResponseEntity<DatosIdentidad> usuario(@PathVariable Long id) {
        return identidad.porId(new UsuarioId(id)).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Datos mínimos de varios usuarios a la vez ({@code ?ids=1,2,3}), para los reportes. Sin DNI completo. */
    @GetMapping("/internal/usuarios")
    List<ResumenUsuario> usuarios(@RequestParam List<Long> ids) {
        return identidad.resumenes(ids);
    }

    /** Clientes registrados en el período, para el reporte de clientes del Administrador. */
    @GetMapping("/internal/reportes/clientes")
    List<ResumenUsuario> clientes(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime desde,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime hasta) {
        return identidad.clientesRegistrados(desde, hasta);
    }
}
