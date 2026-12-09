package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.application.port.in.PrecargaAsistenteUseCase;
import com.projects.kapikua_api.billetera.application.port.in.DetalleRecarga;
import com.projects.kapikua_api.billetera.application.port.in.RecargarUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioAutenticado;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** CU-17: pantalla de recarga y seguimiento del código de pago en tiempo real. */
@Controller
class RecargaController {
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final RecargarUseCase recargar;
    private final PrecargaAsistenteUseCase precarga;
    private final Clock clock;
    private final boolean simulador;

    RecargaController(RecargarUseCase recargar, PrecargaAsistenteUseCase precarga, Clock clock,
                      @Value("${kapikua.simulador.habilitado:false}") boolean simulador) {
        this.recargar = recargar;
        this.precarga = precarga;
        this.clock = clock;
        this.simulador = simulador;
    }

    /** {@code borrador}: identificador del borrador del asistente (ADR-22); solo precarga el monto. */
    @GetMapping("/billetera/recargar")
    String formulario(@AuthenticationPrincipal UsuarioAutenticado usuario,
                      @RequestParam(required = false) String borrador, Model model) {
        var p = precarga.precarga(usuario.usuarioId(), borrador, PrecargaAsistenteUseCase.Operacion.RECARGAR);
        p.ifPresent(x -> model.addAttribute("desdeAsistente", true));
        return mostrarFormulario(usuario, UUID.randomUUID().toString(), p.map(PrecargaAsistenteUseCase.Precarga::monto).orElse(null), model);
    }

    @PostMapping("/billetera/recargar")
    String solicitar(@AuthenticationPrincipal UsuarioAutenticado usuario, @RequestParam String referencia,
                     @RequestParam(required = false) BigDecimal monto, Model model) {
        if (monto == null || monto.signum() <= 0 || monto.scale() > 2) {
            model.addAttribute("error", new ErrorBilletera.MontoInvalido().mensaje());
            return mostrarFormulario(usuario, referencia, monto, model);
        }
        return switch (recargar.solicitar(usuario.usuarioId(), Dinero.de(monto), referencia)) {
            case Result.Ok<Long, ErrorBilletera> ok -> "redirect:/billetera/recargas/" + ok.valor();
            case Result.Err<Long, ErrorBilletera> err -> {
                model.addAttribute("error", err.error().mensaje());
                // Si el error no depende de la referencia se conserva, para no generar dos recargas por un reintento.
                yield mostrarFormulario(usuario, err.error() instanceof ErrorBilletera.ReferenciaInvalida
                        ? UUID.randomUUID().toString() : referencia, monto, model);
            }
        };
    }

    @GetMapping("/billetera/recargas/{id}")
    String detalle(@AuthenticationPrincipal UsuarioAutenticado usuario, @PathVariable Long id, Model model) {
        return poblar(usuario, id, model) ? "billetera/recarga" : "redirect:/billetera";
    }

    @GetMapping("/billetera/recargas/{id}/fragmento")
    String fragmento(@AuthenticationPrincipal UsuarioAutenticado usuario, @PathVariable Long id, Model model) {
        return poblar(usuario, id, model) ? "billetera/recarga :: contenido" : "redirect:/billetera";
    }

    private String mostrarFormulario(UsuarioAutenticado usuario, String referencia, BigDecimal monto, Model model) {
        model.addAttribute("referencia", referencia);
        model.addAttribute("monto", monto);
        switch (recargar.maximo(usuario.usuarioId())) {
            case Result.Ok<Dinero, ErrorBilletera> ok -> model.addAttribute("maximo", ok.valor());
            case Result.Err<Dinero, ErrorBilletera> err -> model.addAttribute("bloqueo", err.error().mensaje());
        }
        return "billetera/recargar";
    }

    record RecargaVista(DetalleRecarga r, String vence, String cierre) {}

    private boolean poblar(UsuarioAutenticado usuario, Long id, Model model) {
        var detalle = recargar.detalle(usuario.usuarioId(), id);
        model.addAttribute("simulador", simulador);
        detalle.ifPresent(r -> model.addAttribute("v", new RecargaVista(r, formatear(r.venceEn()),
                r.fechaCierre() == null ? null : formatear(r.fechaCierre()))));
        return detalle.isPresent();
    }

    private String formatear(java.time.OffsetDateTime fecha) {
        return fecha.atZoneSameInstant(clock.getZone()).format(FECHA);
    }
}
