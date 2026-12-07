package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.infrastructure.adapter.out.canal.CanalRecargaSimulado;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

/**
 * Simulador de la red de recaudación, solo para demostración (kapikua.simulador.habilitado). Hace de agente: registra
 * el pago del código y envía al sistema la notificación firmada, por HTTP, igual que lo haría la red real.
 */
@Controller
@ConditionalOnProperty(name = "kapikua.simulador.habilitado", havingValue = "true")
class SimuladorRedController {
    private final CanalRecargaSimulado red;
    private final EmisorNotificaciones emisor;

    SimuladorRedController(CanalRecargaSimulado red, EmisorNotificaciones emisor) {
        this.red = red;
        this.emisor = emisor;
    }

    @GetMapping("/simulador/red-recaudacion")
    String formulario(@RequestParam(required = false) String codigo, Model model) {
        model.addAttribute("codigo", codigo);
        return "billetera/simulador-red";
    }

    @PostMapping("/simulador/red-recaudacion")
    String pagar(@RequestParam String codigo, HttpServletRequest request, Model model) {
        model.addAttribute("codigo", codigo);
        var orden = red.pagar(codigo);
        if (orden.isEmpty()) {
            model.addAttribute("error", "La red no reconoce ese código de pago.");
            return "billetera/simulador-red";
        }
        var o = orden.get();
        var envio = emisor.enviar(request, NotificacionController.RED_RECAUDACION, Map.of("referencia", o.referencia(),
                "referenciaProveedor", o.referenciaProveedor(), "monto", o.monto().valor()));
        if (envio.aceptado()) model.addAttribute("respuesta", envio.respuesta());
        else model.addAttribute("error", "El sistema respondió " + envio.estado() + ": " + envio.respuesta());
        model.addAttribute("monto", o.monto());
        return "billetera/simulador-red";
    }
}
