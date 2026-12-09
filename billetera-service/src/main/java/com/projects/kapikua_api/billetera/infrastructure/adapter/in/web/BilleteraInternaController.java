package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.application.port.in.ConciliarUseCase;
import com.projects.kapikua_api.billetera.application.port.in.ConsultarBilleteraUseCase;
import com.projects.kapikua_api.billetera.application.port.in.ConsultarCobrosUseCase;
import com.projects.kapikua_api.billetera.application.port.in.EstadoBilleteraUseCase;
import com.projects.kapikua_api.billetera.application.port.in.OperacionTitular;
import com.projects.kapikua_api.billetera.application.port.in.ResumenBilletera;
import com.projects.kapikua_api.billetera.application.port.in.ResumenBilleteraUseCase;
import com.projects.kapikua_api.billetera.application.port.in.SupervisionBilleteraUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * API interna de billetera para cumplimiento, identidad, evaluación y créditos (X-Internal-Token; el gateway no la expone). Es el mismo
 * contenido de {@link SupervisionBilleteraUseCase}, {@link EstadoBilleteraUseCase} y {@link ConciliarUseCase}, por REST.
 */
@RestController
class BilleteraInternaController {
    record Titular(Long usuarioId) {}

    record Estado(boolean bloqueada) {}

    record Motivo(String motivo) {}

    record Registrado(boolean registrado) {}

    record Usuario(Long usuarioId) {}

    record Cobros(int semanas, BigDecimal totalCobrado, int semanasConCobros, int cantidadCobros,
                  int pagadoresDistintos, long diasAntiguedad) {}

    /**
     * ADR-22: lo que asistente-service puede leer de la billetera del cliente. Solo cifras y movimientos: ni el celular
     * ni el nombre del negocio, que no necesita para responder. La descripción del movimiento puede tener texto escrito
     * por otro usuario; el asistente la trata como dato.
     */
    record ResumenParaAsistente(BigDecimal saldo, BigDecimal saldoApartado, BigDecimal saldoTransito,
                                BigDecimal saldoDisponible, BigDecimal topePorOperacion, BigDecimal pagosDisponiblesMes,
                                LocalDate desde, LocalDate hasta, List<MovimientoParaAsistente> movimientos) {}

    record MovimientoParaAsistente(Long transaccionId, String tipo, String descripcion, BigDecimal monto,
                                   OffsetDateTime fecha) {}

    static final int DIAS_ASISTENTE_POR_DEFECTO = 30;
    static final int DIAS_ASISTENTE_MAXIMO = 90;

    private final SupervisionBilleteraUseCase supervision;
    private final EstadoBilleteraUseCase estado;
    private final ConciliarUseCase conciliacion;
    private final ConsultarBilleteraUseCase consulta;
    private final ConsultarCobrosUseCase cobros;
    private final ResumenBilleteraUseCase resumen;
    private final TransactionTemplate transaccion;
    private final Clock clock;

    BilleteraInternaController(SupervisionBilleteraUseCase supervision, EstadoBilleteraUseCase estado,
                               ConciliarUseCase conciliacion, ConsultarBilleteraUseCase consulta,
                               ConsultarCobrosUseCase cobros, ResumenBilleteraUseCase resumen,
                               TransactionTemplate transaccion, Clock clock) {
        this.supervision = supervision;
        this.estado = estado;
        this.conciliacion = conciliacion;
        this.consulta = consulta;
        this.cobros = cobros;
        this.resumen = resumen;
        this.transaccion = transaccion;
        this.clock = clock;
    }

    /** Identidad lo pregunta al registrar: un celular solo puede tener una billetera. */
    @GetMapping("/internal/billeteras/celulares/{celular}")
    Registrado celularRegistrado(@PathVariable String celular) {
        return new Registrado(consulta.celularRegistrado(celular));
    }

    /** Créditos busca al aval por su celular (CU-09). 404: el celular no tiene billetera. */
    @GetMapping("/internal/billeteras/celulares/{celular}/usuario")
    ResponseEntity<Usuario> usuarioPorCelular(@PathVariable String celular) {
        return consulta.usuarioPorCelular(celular).map(u -> ResponseEntity.ok(new Usuario(u.valor())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Evaluación pide los cobros recibidos por el cliente en las últimas {@code semanas} (404: sin billetera). */
    @GetMapping("/internal/billeteras/usuarios/{usuarioId}/cobros")
    ResponseEntity<Cobros> cobros(@PathVariable Long usuarioId,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                                  @RequestParam int semanas) {
        return cobros.cobros(new UsuarioId(usuarioId), fecha, semanas)
                .map(r -> ResponseEntity.ok(new Cobros(r.semanas(), r.totalCobrado().valor(), r.semanasConCobros(),
                        r.cantidadCobros(), r.pagadoresDistintos(), r.diasAntiguedad())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * ADR-22: saldo y movimientos de los últimos {@code dias} (30 por defecto, 90 como máximo) para asistente-service.
     * El asistente envía el usuarioId del JWT de la sesión. 404: el usuario no tiene billetera.
     */
    @GetMapping("/internal/billeteras/usuarios/{usuarioId}/resumen")
    ResponseEntity<ResumenParaAsistente> resumenParaAsistente(@PathVariable Long usuarioId,
                                                              @RequestParam(required = false) Integer dias) {
        var periodo = Math.clamp(dias == null ? DIAS_ASISTENTE_POR_DEFECTO : dias, 1, DIAS_ASISTENTE_MAXIMO);
        var hasta = LocalDate.now(clock);
        return switch (resumen.resumen(new UsuarioId(usuarioId), hasta.minusDays(periodo - 1L), hasta)) {
            case Result.Ok<ResumenBilletera, ErrorBilletera> ok -> {
                var r = ok.valor();
                yield ResponseEntity.ok(new ResumenParaAsistente(r.saldo().valor(), r.saldoApartado().valor(),
                        r.saldoTransito().valor(), r.saldoDisponible().valor(), r.topePorOperacion().valor(),
                        r.pagosDisponibles().valor(), r.desde(), r.hasta(),
                        r.movimientos().stream().map(m -> new MovimientoParaAsistente(m.transaccionId(),
                                m.tipo().codigo(), m.descripcion(), m.monto(), m.fecha())).toList()));
            }
            case Result.Err<ResumenBilletera, ErrorBilletera> err ->
                    ResponseEntity.status(err.error() instanceof ErrorBilletera.BilleteraNoEncontrada ? 404 : 409).build();
        };
    }

    @GetMapping("/internal/billeteras/{id}/titular")
    ResponseEntity<Titular> titular(@PathVariable Long id) {
        return supervision.titularDe(id).map(u -> ResponseEntity.ok(new Titular(u.valor())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/internal/billeteras/{id}/estado")
    Estado estado(@PathVariable Long id) {
        return new Estado(supervision.bloqueada(id));
    }

    @GetMapping("/internal/billeteras/{id}/operaciones")
    List<OperacionTitular> operaciones(@PathVariable Long id,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime desde,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime hasta) {
        return supervision.operacionesDelTitular(id, desde, hasta);
    }

    @GetMapping("/internal/billeteras/{id}/recargas-retiros")
    SupervisionBilleteraUseCase.RecargasYRetiros recargasYRetiros(
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime hasta) {
        return supervision.recargasYRetiros(id, desde, hasta);
    }

    /** 204 si la operación es de ese usuario; 404 si no (un reclamo solo puede citar operaciones propias). */
    @GetMapping("/internal/usuarios/{usuarioId}/transacciones/{transaccionId}")
    ResponseEntity<Void> operacionDelUsuario(@PathVariable Long usuarioId, @PathVariable Long transaccionId) {
        return supervision.comprobante(new UsuarioId(usuarioId), transaccionId).isPresent()
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    /** Bloquear una billetera ya bloqueada no es error. Corre en una transacción propia (el caso de uso la exige). */
    @PostMapping("/internal/billeteras/{id}/bloquear")
    ResponseEntity<String> bloquear(@PathVariable Long id, @RequestBody Motivo cuerpo) {
        return respuesta(transaccion.execute(estadoTx -> {
            var resultado = estado.bloquearPorCumplimiento(id, cuerpo.motivo());
            if (resultado instanceof Result.Err<Void, ErrorBilletera>) estadoTx.setRollbackOnly();
            return resultado;
        }));
    }

    @PostMapping("/internal/billeteras/{id}/retener")
    ResponseEntity<String> retener(@PathVariable Long id, @RequestBody Motivo cuerpo) {
        return respuesta(estado.retener(id, cuerpo.motivo()));
    }

    @PostMapping("/internal/billeteras/{id}/reactivar")
    ResponseEntity<String> reactivar(@PathVariable Long id) {
        return respuesta(estado.reactivar(id));
    }

    /** CU-19: el Administrador adelanta la conciliación de un día (hoy si no se indica). */
    @PostMapping("/internal/conciliacion/ejecutar")
    ConciliarUseCase.ResumenConciliacion conciliar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dia) {
        return conciliacion.conciliar(dia != null ? dia : LocalDate.now(clock));
    }

    private static ResponseEntity<String> respuesta(Result<Void, ErrorBilletera> resultado) {
        return switch (resultado) {
            case Result.Ok<Void, ErrorBilletera> ok -> ResponseEntity.ok().build();
            case Result.Err<Void, ErrorBilletera> err -> ResponseEntity
                    .status(err.error() instanceof ErrorBilletera.BilleteraNoEncontrada ? 404 : 409)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(err.error().mensaje());
        };
    }
}
