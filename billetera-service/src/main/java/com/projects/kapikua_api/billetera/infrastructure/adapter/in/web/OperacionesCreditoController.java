package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.application.port.in.Cargo;
import com.projects.kapikua_api.billetera.application.port.in.OperacionesCreditoUseCase;
import com.projects.kapikua_api.billetera.application.port.in.RetencionUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * API interna que reemplaza a {@link OperacionesCreditoUseCase} para créditos (X-Internal-Token; el gateway no la
 * expone). Cada operación corre en su propia transacción y es idempotente por la referencia: repetirla devuelve el
 * resultado de la primera vez sin mover dinero (con {@code nuevo = false} en los cargos). Un rechazo de billetera
 * responde 422 (404 si no hay billetera) con {@code {codigo, mensaje}}; un conflicto pasajero, 503.
 */
@RestController
class OperacionesCreditoController {
    record Desembolso(Long usuarioId, BigDecimal monto, String referencia, String descripcion) {}

    record Abono(Long transaccionId) {}

    record PedidoCargo(Long usuarioId, BigDecimal monto, BigDecimal usarApartado, boolean exigirTodo,
                       boolean anticipado, String referencia, String descripcion) {}

    record CargoHecho(Long transaccionId, BigDecimal cobrado, BigDecimal deApartado, boolean nuevo) {
        static CargoHecho de(Cargo c) {
            return new CargoHecho(c.transaccionId(), c.cobrado().valor(), c.deApartado().valor(), c.nuevo());
        }
    }

    record PedidoApartado(Long usuarioId, BigDecimal monto, String referencia) {}

    record Monto(BigDecimal monto) {}

    record Reembolso(Long deudor, Long aval, BigDecimal monto, String referencia, String descripcion) {}

    record Configuracion(Long usuarioId, int porcentaje, Long prestamoId) {}

    record Desactivacion(Long usuarioId, Long prestamoId) {}

    record Rechazo(String codigo, String mensaje) {}

    private final OperacionesCreditoUseCase operaciones;
    private final RetencionUseCase retenciones;
    private final EjecutorTransaccional ejecutor;

    OperacionesCreditoController(OperacionesCreditoUseCase operaciones, RetencionUseCase retenciones,
                                 EjecutorTransaccional ejecutor) {
        this.operaciones = operaciones;
        this.retenciones = retenciones;
        this.ejecutor = ejecutor;
    }

    /** CU-10: créditos verifica, antes de confirmar con la Financiera, que el desembolso cabe en la billetera. */
    @GetMapping("/internal/billeteras/{usuarioId}/verificar-ingreso")
    ResponseEntity<?> verificarIngreso(@PathVariable Long usuarioId, @RequestParam BigDecimal monto) {
        return responder(operaciones.verificarIngreso(new UsuarioId(usuarioId), Dinero.de(monto)), ok -> null);
    }

    /** CU-10: abona el desembolso (referencia {@code DES-{codigoCredito}}); un reintento no duplica el abono. */
    @PostMapping("/internal/desembolsos")
    ResponseEntity<?> desembolsar(@RequestBody Desembolso d) {
        return responder(enTransaccion(() -> operaciones.acreditarDesembolso(new UsuarioId(d.usuarioId()),
                Dinero.de(d.monto()), d.referencia(), d.descripcion())), Abono::new);
    }

    /** CU-11 y CU-13: cobra una cuota, un pago anticipado o la retención como aval. Devuelve el cargo. */
    @PostMapping("/internal/cargos")
    ResponseEntity<?> cobrar(@RequestBody PedidoCargo c) {
        return responder(enTransaccion(() -> operaciones.cobrar(new UsuarioId(c.usuarioId()), Dinero.de(c.monto()),
                Dinero.de(c.usarApartado() == null ? BigDecimal.ZERO : c.usarApartado()), c.exigirTodo(),
                c.anticipado(), c.referencia(), c.descripcion())), CargoHecho::de);
    }

    @PostMapping("/internal/apartados")
    ResponseEntity<?> apartar(@RequestBody PedidoApartado a) {
        return responder(enTransaccion(() -> operaciones.apartar(new UsuarioId(a.usuarioId()), Dinero.de(a.monto()),
                a.referencia())), m -> new Monto(m.valor()));
    }

    @PostMapping("/internal/apartados/liberar")
    ResponseEntity<?> liberar(@RequestBody PedidoApartado a) {
        return responder(enTransaccion(() -> operaciones.liberarApartado(new UsuarioId(a.usuarioId()),
                Dinero.de(a.monto()), a.referencia())), m -> new Monto(m.valor()));
    }

    /** RN-33: transfiere del deudor a su aval lo que se le reembolsa. */
    @PostMapping("/internal/reembolsos-aval")
    ResponseEntity<?> reembolsarAval(@RequestBody Reembolso r) {
        return responder(enTransaccion(() -> operaciones.reembolsarAval(new UsuarioId(r.deudor()),
                new UsuarioId(r.aval()), Dinero.de(r.monto()), r.referencia(), r.descripcion())), CargoHecho::de);
    }

    /** CU-06: créditos configura la retención al desembolsar; billetera la aparta en cada cobro. */
    @PostMapping("/internal/retenciones/configurar")
    ResponseEntity<?> configurar(@RequestBody Configuracion c) {
        return responder(enTransaccion(() -> retenciones.configurar(new UsuarioId(c.usuarioId()), c.porcentaje(),
                c.prestamoId())), ok -> null);
    }

    /** CU-06: el préstamo se pagó o se revocó el cargo. Desactivar una retención que ya no está no es error. */
    @PostMapping("/internal/retenciones/desactivar")
    ResponseEntity<?> desactivar(@RequestBody Desactivacion d) {
        return responder(enTransaccion(() -> retenciones.desactivar(new UsuarioId(d.usuarioId()), d.prestamoId())),
                ok -> null);
    }

    /**
     * Dos pedidos con la misma referencia al mismo tiempo: el segundo choca con la restricción UNIQUE de la
     * referencia y, al repetirse, encuentra la operación del primero y la devuelve. Si el conflicto de versión persiste
     * tras los reintentos del ejecutor, responde 503 para que créditos reintente con la misma referencia.
     */
    private <T> Result<T, ErrorBilletera> enTransaccion(Supplier<Result<T, ErrorBilletera>> operacion) {
        try {
            try {
                return ejecutor.ejecutarResultado(operacion);
            } catch (DataIntegrityViolationException e) {
                return ejecutor.ejecutarResultado(operacion);
            }
        } catch (OptimisticLockingFailureException e) {
            return Result.err(new ErrorBilletera.OperacionConcurrente());
        }
    }

    private static <T> ResponseEntity<?> responder(Result<T, ErrorBilletera> resultado, Function<T, ?> cuerpo) {
        return switch (resultado) {
            case Result.Ok<T, ErrorBilletera> ok -> {
                var valor = cuerpo.apply(ok.valor());
                yield valor == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(valor);
            }
            case Result.Err<T, ErrorBilletera> err -> ResponseEntity.status(estado(err.error()))
                    .body(new Rechazo(err.error().codigo(), err.error().mensaje()));
        };
    }

    private static HttpStatus estado(ErrorBilletera error) {
        return switch (error) {
            case ErrorBilletera.BilleteraNoEncontrada e -> HttpStatus.NOT_FOUND;
            case ErrorBilletera.OperacionConcurrente e -> HttpStatus.SERVICE_UNAVAILABLE;
            case ErrorBilletera.ParametrosNoDisponibles e -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    }
}
