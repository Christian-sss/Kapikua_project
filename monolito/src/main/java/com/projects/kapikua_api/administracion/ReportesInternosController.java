package com.projects.kapikua_api.administracion;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Datos de los reportes del Administrador para cumplimiento-service ({@code GET /internal/reportes/{tipo}}). Mientras
 * créditos siga en el monolito, sus reportes (créditos y cobranza) viven aquí; los de clientes, transacciones y
 * conciliación los entrega billetera-service.
 */
@RestController
class ReportesInternosController {
    private final ReportesConsulta consulta;

    ReportesInternosController(ReportesConsulta consulta) {
        this.consulta = consulta;
    }

    @GetMapping("/internal/reportes/{tipo}")
    ResponseEntity<?> reporte(@PathVariable String tipo,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                              @RequestParam(required = false) String estado,
                              @RequestParam(required = false, defaultValue = "" + ReportesConsulta.MAX_FILAS) int limite) {
        // El día se reconoce porque el período dura exactamente un día (un mes nunca dura uno).
        var periodo = new Periodo(desde, hasta, desde.plusDays(1).equals(hasta), null, null);
        return switch (tipo) {
            case "creditos" -> ResponseEntity.ok(consulta.creditos(periodo, estado, limite));
            case "cobranza" -> ResponseEntity.ok(consulta.cobranza(periodo, estado, limite));
            default -> ResponseEntity.notFound().build();
        };
    }
}
