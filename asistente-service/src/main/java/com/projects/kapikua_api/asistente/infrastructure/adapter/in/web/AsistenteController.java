package com.projects.kapikua_api.asistente.infrastructure.adapter.in.web;

import com.projects.kapikua_api.asistente.application.port.in.BorrarConversacionesUseCase;
import com.projects.kapikua_api.asistente.application.port.in.ConsultarConversacionesUseCase;
import com.projects.kapikua_api.asistente.application.port.in.ConversarUseCase;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioAutenticado;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Pantalla del asistente. El cliente sale siempre del JWT validado ({@code @AuthenticationPrincipal}): ninguna ruta ni
 * formulario recibe un {@code usuarioId}. Otorgar o revocar el consentimiento lo atiende identidad (el gateway envía
 * {@code /asistente/consentimiento/**} allá), porque es quien tiene permiso de escribir consentimientos.
 */
@Controller
class AsistenteController {
    private final ConversarUseCase conversar;
    private final ConsultarConversacionesUseCase consultar;
    private final BorrarConversacionesUseCase borrar;

    AsistenteController(ConversarUseCase conversar, ConsultarConversacionesUseCase consultar,
                        BorrarConversacionesUseCase borrar) {
        this.conversar = conversar;
        this.consultar = consultar;
        this.borrar = borrar;
    }

    @GetMapping("/asistente")
    String inicio(@AuthenticationPrincipal UsuarioAutenticado usuario,
                  @RequestParam(name = "c", required = false) Long conversacion,
                  Model model, HttpServletResponse respuesta) {
        return pantalla(usuario, conversacion, null, null, model, respuesta);
    }

    @PostMapping("/asistente/mensajes")
    String enviar(@AuthenticationPrincipal UsuarioAutenticado usuario,
                  @RequestParam(name = "texto", required = false) String texto,
                  @RequestParam(name = "c", required = false) Long conversacion,
                  Model model, HttpServletResponse respuesta) {
        return switch (conversar.enviar(usuario.usuarioId(), conversacion, texto)) {
            case Result.Ok<ConversarUseCase.Respuesta, ErrorAsistente> ok ->
                    "redirect:/asistente?c=" + ok.valor().conversacionId();
            case Result.Err<ConversarUseCase.Respuesta, ErrorAsistente> err ->
                    pantalla(usuario, conversacion, err.error(), texto, model, respuesta);
        };
    }

    @PostMapping("/asistente/conversaciones/{id}/borrar")
    String borrarUna(@AuthenticationPrincipal UsuarioAutenticado usuario, @PathVariable long id,
                     Model model, HttpServletResponse respuesta) {
        return switch (borrar.borrar(usuario.usuarioId(), id)) {
            case Result.Ok<Void, ErrorAsistente> ok -> "redirect:/asistente";
            case Result.Err<Void, ErrorAsistente> err -> pantalla(usuario, null, err.error(), null, model, respuesta);
        };
    }

    @PostMapping("/asistente/conversaciones/borrar")
    String borrarTodas(@AuthenticationPrincipal UsuarioAutenticado usuario) {
        borrar.borrarTodas(usuario.usuarioId());
        return "redirect:/asistente";
    }

    private String pantalla(UsuarioAutenticado usuario, Long conversacionId, ErrorAsistente error, String texto,
                            Model model, HttpServletResponse respuesta) {
        var id = usuario.usuarioId();
        List<Mensaje> mensajes = List.of();
        ErrorAsistente problema = error;
        Long abierta = conversacionId;
        if (conversacionId != null) {
            switch (consultar.ver(id, conversacionId)) {
                case Result.Ok<ConsultarConversacionesUseCase.Detalle, ErrorAsistente> ok -> mensajes = ok.valor().mensajes();
                case Result.Err<ConsultarConversacionesUseCase.Detalle, ErrorAsistente> err -> {
                    abierta = null;
                    if (problema == null) problema = err.error();
                }
            }
        }
        switch (consultar.estado(id)) {
            case Result.Ok<ConsultarConversacionesUseCase.Estado, ErrorAsistente> ok -> model.addAttribute("estado", ok.valor());
            case Result.Err<ConsultarConversacionesUseCase.Estado, ErrorAsistente> err -> {
                if (problema == null) problema = err.error();
            }
        }
        if (problema != null) {
            respuesta.setStatus(estadoHttp(problema).value());
            model.addAttribute("error", problema.mensaje());
            model.addAttribute("codigoError", problema.codigo());
        }
        model.addAttribute("conversaciones", consultar.listar(id));
        model.addAttribute("abierta", abierta);
        model.addAttribute("mensajes", mensajes);
        model.addAttribute("texto", texto);
        return "asistente/asistente";
    }

    private static HttpStatus estadoHttp(ErrorAsistente error) {
        return switch (error) {
            case ErrorAsistente.ConsentimientoRequerido e -> HttpStatus.CONFLICT;
            case ErrorAsistente.LimiteDiarioAlcanzado e -> HttpStatus.TOO_MANY_REQUESTS;
            case ErrorAsistente.ModeloNoDisponible e -> HttpStatus.SERVICE_UNAVAILABLE;
            case ErrorAsistente.ConsentimientoNoVerificable e -> HttpStatus.SERVICE_UNAVAILABLE;
            case ErrorAsistente.DatosNoDisponibles e -> HttpStatus.SERVICE_UNAVAILABLE;
            case ErrorAsistente.PresupuestoMensualAgotado e -> HttpStatus.SERVICE_UNAVAILABLE;
            case ErrorAsistente.MensajeInvalido e -> HttpStatus.BAD_REQUEST;
            case ErrorAsistente.ConversacionNoEncontrada e -> HttpStatus.NOT_FOUND;
        };
    }
}
