package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.application.port.in.NotificacionesBancoUseCase;
import com.projects.kapikua_api.billetera.application.port.in.NotificacionesProveedorUseCase;
import com.projects.kapikua_api.billetera.application.port.in.NotificacionesProveedorUseCase.DepositoNotificado;
import com.projects.kapikua_api.billetera.application.port.in.NotificacionesProveedorUseCase.Resultado;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * POST /notificaciones/{proveedor} (ADR-04): fuera de la sesión y del CSRF, pero solo acepta cuerpos firmados con
 * HMAC-SHA256 y un sello de tiempo reciente. Es idempotente: una notificación repetida responde 200 sin acreditar de
 * nuevo, para que el proveedor deje de reintentar.
 */
@RestController
class NotificacionController {
    static final String RED_RECAUDACION = "red-recaudacion";
    static final String BANCO = "banco";
    private static final Logger log = LoggerFactory.getLogger(NotificacionController.class);

    record DepositoJson(String referencia, String referenciaProveedor, BigDecimal monto) {
    }

    /** estado: COMPLETADO o RECHAZADO. */
    record RetiroJson(String referencia, String referenciaBanco, String estado, String motivo) {
    }

    private final NotificacionesProveedorUseCase notificaciones;
    private final NotificacionesBancoUseCase banco;
    private final FirmaNotificaciones firma;
    private final ObjectMapper json;

    NotificacionController(NotificacionesProveedorUseCase notificaciones, NotificacionesBancoUseCase banco,
                           FirmaNotificaciones firma, ObjectMapper json) {
        this.notificaciones = notificaciones;
        this.banco = banco;
        this.firma = firma;
        this.json = json;
    }

    @PostMapping(path = "/notificaciones/{proveedor}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, String>> recibir(@PathVariable String proveedor,
                                                @RequestHeader(name = "X-Firma", required = false) String firmaRecibida,
                                                @RequestHeader(name = "X-Timestamp", required = false) Long sello,
                                                @RequestBody String cuerpo) {
        if (!(RED_RECAUDACION.equals(proveedor) || BANCO.equals(proveedor)) || !firma.conoce(proveedor)) {
            return respuesta(HttpStatus.NOT_FOUND, "PROVEEDOR_DESCONOCIDO");
        }
        if (sello == null || !firma.esValida(proveedor, sello, cuerpo, firmaRecibida)) {
            log.warn("Notificación de {} rechazada: firma inválida o ausente", proveedor);
            return respuesta(HttpStatus.UNAUTHORIZED, "FIRMA_INVALIDA");
        }
        try {
            return BANCO.equals(proveedor)
                    ? retiro(json.readValue(cuerpo, RetiroJson.class), Instant.ofEpochSecond(sello))
                    : deposito(json.readValue(cuerpo, DepositoJson.class), Instant.ofEpochSecond(sello));
        } catch (JacksonException e) {
            log.warn("Notificación de {} rechazada: cuerpo ilegible", proveedor);
            return respuesta(HttpStatus.BAD_REQUEST, "CUERPO_INVALIDO");
        }
    }

    private ResponseEntity<Map<String, String>> retiro(RetiroJson r, Instant sello) {
        var completado = "COMPLETADO".equals(r.estado());
        if (!completado && !"RECHAZADO".equals(r.estado())) return respuesta(HttpStatus.BAD_REQUEST, "ESTADO_INVALIDO");
        var informe = new NotificacionesBancoUseCase.InformeRetiro(r.referencia(), r.referenciaBanco(), completado,
                r.motivo());
        return switch (banco.retiroInformado(informe, sello)) {
            case Result.Ok<NotificacionesBancoUseCase.Resultado, ErrorBilletera> ok ->
                    respuesta(HttpStatus.OK, ok.valor().name());
            case Result.Err<NotificacionesBancoUseCase.Resultado, ErrorBilletera> err -> {
                log.warn("Notificación del banco para {} rechazada: {}", r.referencia(), err.error().mensaje());
                yield respuesta(estadoDe(err.error()), err.error().codigo());
            }
        };
    }

    private ResponseEntity<Map<String, String>> deposito(DepositoJson d, Instant sello) {
        if (d.monto() == null || d.monto().signum() <= 0 || d.monto().scale() > 2) {
            return respuesta(HttpStatus.BAD_REQUEST, "MONTO_INVALIDO");
        }
        var deposito = new DepositoNotificado(d.referencia(), d.referenciaProveedor(), Dinero.de(d.monto()));
        return switch (notificaciones.depositoRecibido(deposito, sello)) {
            case Result.Ok<Resultado, ErrorBilletera> ok -> respuesta(HttpStatus.OK, ok.valor().name());
            case Result.Err<Resultado, ErrorBilletera> err -> {
                log.warn("Notificación {} de la red rechazada: {}", d.referenciaProveedor(), err.error().mensaje());
                yield respuesta(estadoDe(err.error()), err.error().codigo());
            }
        };
    }

    private static HttpStatus estadoDe(ErrorBilletera error) {
        return switch (error) {
            case ErrorBilletera.NotificacionInvalida e -> HttpStatus.UNAUTHORIZED;
            case ErrorBilletera.RecargaNoEncontrada e -> HttpStatus.NOT_FOUND;
            case ErrorBilletera.RetiroNoEncontrado e -> HttpStatus.NOT_FOUND;
            case ErrorBilletera.MontoNoCoincide e -> HttpStatus.UNPROCESSABLE_CONTENT;
            case ErrorBilletera.RecargaCerrada e -> HttpStatus.CONFLICT;
            default -> HttpStatus.SERVICE_UNAVAILABLE;
        };
    }

    private static ResponseEntity<Map<String, String>> respuesta(HttpStatus estado, String resultado) {
        return ResponseEntity.status(estado).body(Map.of("resultado", resultado));
    }
}
