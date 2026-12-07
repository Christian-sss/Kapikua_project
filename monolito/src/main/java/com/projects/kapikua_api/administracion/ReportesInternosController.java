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
 * clientes, billetera, evaluación y créditos sigan en el monolito, estas consultas viven aquí; al salir cada contexto,
 * su endpoint se va con él. La conciliación devuelve las recargas y retiros sin resultado: lo calcula cumplimiento.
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
            case "clientes" -> ResponseEntity.ok(consulta.clientes(periodo, estado, limite));
            case "transacciones" -> ResponseEntity.ok(consulta.transacciones(periodo, estado, limite));
            case "creditos" -> ResponseEntity.ok(consulta.creditos(periodo, estado, limite));
            case "cobranza" -> ResponseEntity.ok(consulta.cobranza(periodo, estado, limite));
            case "conciliacion" -> ResponseEntity.ok(consulta.operacionesExternas(periodo));
            default -> ResponseEntity.notFound().build();
        };
    }
}
