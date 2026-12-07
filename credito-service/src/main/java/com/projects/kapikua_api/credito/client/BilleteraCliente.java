package com.projects.kapikua_api.credito.client;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.function.Function;

/**
 * Créditos opera la billetera por la API interna de billetera-service (reemplaza a {@code OperacionesCreditoUseCase},
 * que antes se llamaba en el mismo proceso y la misma transacción). Cada operación es idempotente por la referencia.
 * Un rechazo llega como 4xx con {@code {codigo, mensaje}}: el mensaje se muestra igual que antes y "saldo
 * insuficiente" ({@code BI-07}) se distingue en los cargos. Sin respuesta, el mensaje es el de servicio no disponible;
 * en el desembolso, "sin respuesta" ({@code BilleteraNoDisponible}) se distingue del rechazo porque la saga lo reintenta.
 */
@Component
class BilleteraCliente implements OperacionesBilletera {
    static final String SALDO_INSUFICIENTE = "BI-07";

    record Desembolso(Long usuarioId, BigDecimal monto, String referencia, String descripcion) {}

    record Abono(Long transaccionId) {}

    record PedidoCargo(Long usuarioId, BigDecimal monto, BigDecimal usarApartado, boolean exigirTodo,
                       boolean anticipado, String referencia, String descripcion) {}

    record CargoHecho(Long transaccionId, BigDecimal cobrado, BigDecimal deApartado, boolean nuevo) {
        Cargo aCargo() {
            return new Cargo(transaccionId, Dinero.de(cobrado), Dinero.de(deApartado), nuevo);
        }
    }

    record PedidoApartado(Long usuarioId, BigDecimal monto, String referencia) {}

    record Monto(BigDecimal monto) {}

    record Reembolso(Long deudor, Long aval, BigDecimal monto, String referencia, String descripcion) {}

    record Configuracion(Long usuarioId, int porcentaje, Long prestamoId) {}

    record Desactivacion(Long usuarioId, Long prestamoId) {}

    record Usuario(Long usuarioId) {}

    record Rechazo(String codigo, String mensaje) {}

    private final ClienteInterno billetera;
    private final JsonMapper json;

    BilleteraCliente(@Qualifier("billetera") ClienteInterno billetera, JsonMapper json) {
        this.billetera = billetera;
        this.json = json;
    }

    @Override
    public Result<Void, ErrorCredito> verificarIngreso(UsuarioId usuarioId, Dinero monto) {
        return billetera.get("/internal/billeteras/{usuarioId}/verificar-ingreso?monto={monto}", Void.class,
                        usuarioId.valor(), monto.valor())
                .<Void>map(ok -> null)
                .mapErr(e -> e.tipo() == ErrorInterno.Tipo.NO_DISPONIBLE
                        ? new ErrorCredito.BilleteraNoDisponible()
                        : new ErrorCredito.DesembolsoNoPermitido(rechazo(e).mensaje()));
    }

    @Override
    public Result<Long, ErrorCredito> acreditarDesembolso(UsuarioId usuarioId, Dinero monto, String referencia,
                                                          String descripcion) {
        return billetera.post("/internal/desembolsos",
                        new Desembolso(usuarioId.valor(), monto.valor(), referencia, descripcion), Abono.class)
                .map(Abono::transaccionId)
                .mapErr(e -> e.tipo() == ErrorInterno.Tipo.NO_DISPONIBLE
                        ? new ErrorCredito.BilleteraNoDisponible()
                        : new ErrorCredito.DesembolsoNoPermitido(rechazo(e).mensaje()));
    }

    @Override
    public Optional<UsuarioId> usuarioPorCelular(String celular) {
        return switch (billetera.get("/internal/billeteras/celulares/{celular}/usuario", Usuario.class, celular)) {
            case Result.Ok<Usuario, ErrorInterno> ok -> Optional.of(new UsuarioId(ok.valor().usuarioId()));
            case Result.Err<Usuario, ErrorInterno> err when err.error().estado() == 404 -> Optional.empty();
            case Result.Err<Usuario, ErrorInterno> err -> throw new IllegalStateException(
                    "No se pudo consultar la billetera del aval: " + err.error().mensaje());
        };
    }

    @Override
    public Dinero apartar(UsuarioId usuarioId, Dinero monto, String referencia) {
        return billetera.post("/internal/apartados", new PedidoApartado(usuarioId.valor(), monto.valor(), referencia),
                Monto.class) instanceof Result.Ok<Monto, ErrorInterno> ok ? Dinero.de(ok.valor().monto()) : Dinero.CERO;
    }

    @Override
    public Result<Void, ErrorCredito> liberarApartado(UsuarioId usuarioId, Dinero monto, String referencia) {
        if (monto.esCero()) return Result.ok();
        return billetera.post("/internal/apartados/liberar",
                        new PedidoApartado(usuarioId.valor(), monto.valor(), referencia), Monto.class)
                .<Void>map(ok -> null)
                .mapErr(e -> new ErrorCredito.OperacionBilleteraNoPermitida(rechazo(e).mensaje()));
    }

    @Override
    public Result<Cargo, ErrorCredito> cobrar(UsuarioId usuarioId, Dinero monto, Dinero usarApartado, boolean exigirTodo,
                                              boolean anticipado, String referencia, String descripcion) {
        return billetera.post("/internal/cargos", new PedidoCargo(usuarioId.valor(), monto.valor(), usarApartado.valor(),
                        exigirTodo, anticipado, referencia, descripcion), CargoHecho.class)
                .map(CargoHecho::aCargo)
                .mapErr(errorDeCargo(monto));
    }

    @Override
    public Result<Cargo, ErrorCredito> reembolsarAval(UsuarioId deudor, UsuarioId aval, Dinero monto,
                                                      String referencia, String descripcion) {
        return billetera.post("/internal/reembolsos-aval",
                        new Reembolso(deudor.valor(), aval.valor(), monto.valor(), referencia, descripcion), CargoHecho.class)
                .map(CargoHecho::aCargo)
                .mapErr(errorDeCargo(monto));
    }

    @Override
    public Result<Void, ErrorCredito> configurarRetencion(UsuarioId usuarioId, int porcentaje, Long prestamoId) {
        return billetera.post("/internal/retenciones/configurar",
                        new Configuracion(usuarioId.valor(), porcentaje, prestamoId), Void.class)
                .<Void>map(ok -> null)
                .mapErr(e -> new ErrorCredito.OperacionBilleteraNoPermitida(rechazo(e).mensaje()));
    }

    @Override
    public Result<Void, ErrorCredito> desactivarRetencion(UsuarioId usuarioId, Long prestamoId) {
        return billetera.post("/internal/retenciones/desactivar", new Desactivacion(usuarioId.valor(), prestamoId),
                        Void.class)
                .<Void>map(ok -> null)
                .mapErr(e -> new ErrorCredito.OperacionBilleteraNoPermitida(rechazo(e).mensaje()));
    }

    private Function<ErrorInterno, ErrorCredito> errorDeCargo(Dinero monto) {
        return e -> {
            var rechazo = rechazo(e);
            return SALDO_INSUFICIENTE.equals(rechazo.codigo())
                    ? new ErrorCredito.SaldoInsuficienteParaPagar(monto.toString())
                    : new ErrorCredito.OperacionBilleteraNoPermitida(rechazo.mensaje());
        };
    }

    /** El {@code {codigo, mensaje}} de billetera; si no llegó (sin respuesta o cuerpo extraño), el mensaje genérico. */
    private Rechazo rechazo(ErrorInterno error) {
        if (error.tipo() == ErrorInterno.Tipo.RECHAZADO && error.detalle() != null && !error.detalle().isBlank()) {
            try {
                var rechazo = json.readValue(error.detalle(), Rechazo.class);
                if (rechazo.mensaje() != null) return rechazo;
            } catch (JacksonException e) {
                // Cuerpo que no es {codigo, mensaje}: se usa el mensaje genérico.
            }
        }
        return new Rechazo(error.codigo(), error.mensaje());
    }
}
