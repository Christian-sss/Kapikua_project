package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.application.port.in.PrecargaAsistenteUseCase;
import com.projects.kapikua_api.billetera.application.port.in.CuentaDestinoUseCase;
import com.projects.kapikua_api.billetera.application.port.in.DetalleRetiro;
import com.projects.kapikua_api.billetera.application.port.in.RetirarUseCase;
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
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** CU-18: cuenta de destino propia, retiro con código de un solo uso y seguimiento en tiempo real. */
@Controller
class RetiroController {
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final RetirarUseCase retirar;
    private final CuentaDestinoUseCase cuentas;
    private final PrecargaAsistenteUseCase precarga;
    private final Clock clock;
    private final boolean simulador;

    RetiroController(RetirarUseCase retirar, CuentaDestinoUseCase cuentas, PrecargaAsistenteUseCase precarga, Clock clock,
                     @Value("${kapikua.simulador.habilitado:false}") boolean simulador) {
        this.retirar = retirar;
        this.cuentas = cuentas;
        this.precarga = precarga;
        this.clock = clock;
        this.simulador = simulador;
    }

    // ------------------------------------------------------------ Cuenta de destino

    @GetMapping("/billetera/cuenta-destino")
    String cuenta(@AuthenticationPrincipal UsuarioAutenticado usuario, Model model) {
        cuentas.cuenta(usuario.usuarioId()).ifPresent(c -> model.addAttribute("actual", c));
        return "billetera/cuenta-destino";
    }

    @PostMapping("/billetera/cuenta-destino")
    String verificar(@AuthenticationPrincipal UsuarioAutenticado usuario, @RequestParam String cci, Model model) {
        return switch (cuentas.verificar(usuario.usuarioId(), cci)) {
            case Result.Ok<CuentaDestinoUseCase.VerificacionCuenta, ErrorBilletera> ok -> {
                model.addAttribute("v", ok.valor());
                yield "billetera/cuenta-destino-confirmar";
            }
            case Result.Err<CuentaDestinoUseCase.VerificacionCuenta, ErrorBilletera> err -> {
                model.addAttribute("error", err.error().mensaje());
                model.addAttribute("cci", cci);
                yield cuenta(usuario, model);
            }
        };
    }

    @PostMapping("/billetera/cuenta-destino/confirmar")
    String registrar(@AuthenticationPrincipal UsuarioAutenticado usuario, @RequestParam String cci,
                     @RequestParam(defaultValue = "") String codigo, Model model) {
        return switch (cuentas.registrar(usuario.usuarioId(), cci, codigo)) {
            case Result.Ok<Void, ErrorBilletera> ok -> "redirect:/billetera/retirar?cuenta";
            case Result.Err<Void, ErrorBilletera> err -> {
                model.addAttribute("error", err.error().mensaje());
                model.addAttribute("cci", cci);
                yield cuenta(usuario, model);
            }
        };
    }

    // ------------------------------------------------------------ Retiro

    @GetMapping("/billetera/retirar")
    String formulario(@AuthenticationPrincipal UsuarioAutenticado usuario,
                      @RequestParam(required = false) String cuenta,
                      @RequestParam(required = false) String borrador, Model model) {
        if (cuentas.cuenta(usuario.usuarioId()).isEmpty()) return "redirect:/billetera/cuenta-destino";
        if (cuenta != null) model.addAttribute("aviso", "Registramos tu cuenta de destino.");
        // ADR-22: el borrador del asistente solo precarga el monto; el retiro se confirma con el código, como siempre.
        var p = precarga.precarga(usuario.usuarioId(), borrador, PrecargaAsistenteUseCase.Operacion.RETIRAR);
        p.ifPresent(x -> model.addAttribute("desdeAsistente", true));
        return mostrarFormulario(usuario, UUID.randomUUID().toString(), p.map(PrecargaAsistenteUseCase.Precarga::monto).orElse(null), model);
    }

    @PostMapping("/billetera/retirar")
    String preparar(@AuthenticationPrincipal UsuarioAutenticado usuario, @RequestParam String referencia,
                    @RequestParam(required = false) BigDecimal monto, Model model) {
        if (monto == null || monto.signum() <= 0 || monto.scale() > 2) {
            model.addAttribute("error", new ErrorBilletera.MontoInvalido().mensaje());
            return mostrarFormulario(usuario, referencia, monto, model);
        }
        return switch (retirar.preparar(usuario.usuarioId(), Dinero.de(monto), referencia)) {
            case Result.Ok<RetirarUseCase.PreparacionRetiro, ErrorBilletera> ok -> {
                model.addAttribute("p", ok.valor());
                yield "billetera/retirar-confirmar";
            }
            case Result.Err<RetirarUseCase.PreparacionRetiro, ErrorBilletera> err -> {
                if (err.error() instanceof ErrorBilletera.SinCuentaDestino) yield "redirect:/billetera/cuenta-destino";
                model.addAttribute("error", err.error().mensaje());
                yield mostrarFormulario(usuario, referencia, monto, model);
            }
        };
    }

    @PostMapping("/billetera/retirar/confirmar")
    String confirmar(@AuthenticationPrincipal UsuarioAutenticado usuario, @RequestParam String referencia,
                     @RequestParam BigDecimal monto, @RequestParam(defaultValue = "") String codigo, Model model) {
        return switch (retirar.retirar(usuario.usuarioId(), Dinero.de(monto), referencia, codigo)) {
            case Result.Ok<Long, ErrorBilletera> ok -> "redirect:/billetera/retiros/" + ok.valor();
            case Result.Err<Long, ErrorBilletera> err -> {
                model.addAttribute("error", err.error().mensaje());
                yield mostrarFormulario(usuario, referencia, monto, model);
            }
        };
    }

    @GetMapping("/billetera/retiros/{id}")
    String detalle(@AuthenticationPrincipal UsuarioAutenticado usuario, @PathVariable Long id, Model model) {
        return poblar(usuario, id, model) ? "billetera/retiro" : "redirect:/billetera";
    }

    @GetMapping("/billetera/retiros/{id}/fragmento")
    String fragmento(@AuthenticationPrincipal UsuarioAutenticado usuario, @PathVariable Long id, Model model) {
        return poblar(usuario, id, model) ? "billetera/retiro :: contenido" : "redirect:/billetera";
    }

    private String mostrarFormulario(UsuarioAutenticado usuario, String referencia, BigDecimal monto, Model model) {
        model.addAttribute("referencia", referencia);
        model.addAttribute("monto", monto);
        cuentas.cuenta(usuario.usuarioId()).ifPresent(c -> model.addAttribute("cuenta", c));
        switch (retirar.maximo(usuario.usuarioId())) {
            case Result.Ok<Dinero, ErrorBilletera> ok -> model.addAttribute("maximo", ok.valor());
            case Result.Err<Dinero, ErrorBilletera> err -> model.addAttribute("bloqueo", err.error().mensaje());
        }
        return "billetera/retirar";
    }

    record RetiroVista(DetalleRetiro r, String fecha, String cierre) {}

    private boolean poblar(UsuarioAutenticado usuario, Long id, Model model) {
        var detalle = retirar.detalle(usuario.usuarioId(), id);
        model.addAttribute("simulador", simulador);
        detalle.ifPresent(r -> model.addAttribute("v", new RetiroVista(r, formatear(r.fecha()),
                r.fechaCierre() == null ? null : formatear(r.fechaCierre()))));
        return detalle.isPresent();
    }

    private String formatear(OffsetDateTime fecha) {
        return fecha.atZoneSameInstant(clock.getZone()).format(FECHA);
    }
}
