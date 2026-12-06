package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.infrastructure.adapter.out.canal.CanalRetiroSimulado;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.HashMap;

/**
 * Simulador del banco, solo para demostración: muestra las órdenes de retiro recibidas y permite confirmarlas o
 * rechazarlas; cada decisión llega al sistema como notificación firmada, igual que lo haría el banco real.
 */
@Controller
@ConditionalOnProperty(name = "kapikua.simulador.habilitado", havingValue = "true")
class SimuladorBancoController {
    private final CanalRetiroSimulado banco;
    private final EmisorNotificaciones emisor;

    SimuladorBancoController(CanalRetiroSimulado banco, EmisorNotificaciones emisor) {
        this.banco = banco;
        this.emisor = emisor;
    }

    @GetMapping("/simulador/banco")
    String ordenes(Model model) {
        model.addAttribute("ordenes", banco.ordenes());
        return "billetera/simulador-banco";
    }

    @PostMapping("/simulador/banco")
    String resolver(@RequestParam String referencia, @RequestParam boolean completar,
                    @RequestParam(required = false) String motivo, HttpServletRequest request, Model model) {
        var orden = banco.resolver(referencia, completar,
                motivo == null || motivo.isBlank() ? "Cuenta de destino cerrada" : motivo.strip());
        if (orden.isEmpty()) {
            model.addAttribute("error", "El banco no tiene esa orden.");
        } else {
            var o = orden.get();
            var datos = new HashMap<String, Object>();
            datos.put("referencia", o.referencia());
            datos.put("referenciaBanco", o.referenciaBanco());
            datos.put("estado", "COMPLETADA".equals(o.estado()) ? "COMPLETADO" : "RECHAZADO");
            if (o.motivo() != null) datos.put("motivo", o.motivo());
            var envio = emisor.enviar(request, NotificacionController.BANCO, datos);
            if (envio.aceptado()) model.addAttribute("respuesta", envio.respuesta());
            else model.addAttribute("error", "El sistema respondió " + envio.estado() + ": " + envio.respuesta());
        }
        model.addAttribute("ordenes", banco.ordenes());
        return "billetera/simulador-banco";
    }
}
