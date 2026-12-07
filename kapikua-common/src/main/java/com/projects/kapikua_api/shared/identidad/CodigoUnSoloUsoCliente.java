package com.projects.kapikua_api.shared.identidad;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso;

import java.util.Map;

/**
 * {@link CodigoUnSoloUso} por REST: los códigos los genera y guarda identidad-service
 * ({@code POST /internal/otp} y {@code POST /internal/otp/validar}). Si identidad no responde, sube una excepción: sin
 * código no se puede confirmar la operación.
 */
public class CodigoUnSoloUsoCliente implements CodigoUnSoloUso {
    record CodigoGenerado(String codigo) {}

    private final ClienteInterno cliente;

    public CodigoUnSoloUsoCliente(ClienteInterno cliente) {
        this.cliente = cliente;
    }

    @Override
    public String generar(UsuarioId usuarioId, Proposito proposito, String detalleOperacion) {
        var cuerpo = Map.of("usuarioId", usuarioId.valor(), "proposito", proposito, "detalle", detalleOperacion);
        return switch (cliente.post("/internal/otp", cuerpo, CodigoGenerado.class)) {
            case Result.Ok<CodigoGenerado, ErrorInterno> ok -> ok.valor().codigo();
            case Result.Err<CodigoGenerado, ErrorInterno> err -> throw falla(err.error());
        };
    }

    @Override
    public Result<Void, CodigoError> validar(UsuarioId usuarioId, Proposito proposito, String detalleOperacion,
                                             String codigo) {
        var cuerpo = Map.of("usuarioId", usuarioId.valor(), "proposito", proposito, "detalle", detalleOperacion,
                "codigo", codigo == null ? "" : codigo);
        return switch (cliente.post("/internal/otp/validar", cuerpo, Void.class)) {
            case Result.Ok<Void, ErrorInterno> ok -> Result.ok();
            case Result.Err<Void, ErrorInterno> err -> {
                var error = err.error();
                if (error.tipo() == ErrorInterno.Tipo.RECHAZADO && error.estado() == 422) {
                    yield Result.err(error.detalle() != null && error.detalle().contains("CO-01")
                            ? new CodigoError.Invalido() : new CodigoError.Vencido());
                }
                throw falla(error);
            }
        };
    }

    private static IllegalStateException falla(ErrorInterno error) {
        return new IllegalStateException("Falló la llamada a identidad (" + error.tipo() + ", " + error.estado() + "): "
                + error.detalle());
    }
}
