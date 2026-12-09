package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.in.web;

import com.projects.kapikua_api.cumplimiento.application.port.in.ConsultarParametrosVigentesUseCase;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** API interna: los demás servicios leen de aquí los parámetros vigentes (protegida por X-Internal-Token). */
@RestController
@RequestMapping("/internal/parametros")
class ParametrosInternosController {
    private final ConsultarParametrosVigentesUseCase parametros;
    private final Clock clock;

    ParametrosInternosController(ConsultarParametrosVigentesUseCase parametros, Clock clock) {
        this.parametros = parametros;
        this.clock = clock;
    }

    /**
     * {@code codigo -> valor} de los parámetros vigentes a la fecha (hoy si no se indica). Con {@code codigos} devuelve solo
     * esos; un código sin valor vigente no aparece y quien llama decide qué hacer.
     */
    @GetMapping("/vigentes")
    Map<String, BigDecimal> vigentes(@RequestParam(required = false) List<String> codigos,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
        var dia = fecha != null ? fecha : LocalDate.now(clock);
        var vigentes = parametros.vigentes(dia);
        if (codigos == null || codigos.isEmpty()) return new LinkedHashMap<>(vigentes);
        var filtrados = new LinkedHashMap<String, BigDecimal>();
        for (var codigo : codigos) {
            var valor = vigentes.get(codigo);
            if (valor != null) filtrados.put(codigo, valor);
        }
        return filtrados;
    }
}
