package com.projects.kapikua_api.credito.client;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

/**
 * Lo que créditos pide a billetera-service. Las operaciones que mueven saldo son idempotentes por la referencia:
 * repetir la misma referencia no vuelve a mover dinero (los cargos repetidos llegan con {@code nuevo = false}).
 */
public interface OperacionesBilletera {
    Result<Void, ErrorCredito> verificarIngreso(UsuarioId usuarioId, Dinero monto);

    Result<Long, ErrorCredito> acreditarDesembolso(UsuarioId usuarioId, Dinero monto, String referencia, String descripcion);

    Optional<UsuarioId> usuarioPorCelular(String celular);

    /** Aparta hasta {@code monto} del saldo disponible y devuelve lo apartado (cero si billetera no pudo). */
    Dinero apartar(UsuarioId usuarioId, Dinero monto, String referencia);

    Result<Void, ErrorCredito> liberarApartado(UsuarioId usuarioId, Dinero monto, String referencia);

    Result<Cargo, ErrorCredito> cobrar(UsuarioId usuarioId, Dinero monto, Dinero usarApartado, boolean exigirTodo,
                                       boolean anticipado, String referencia, String descripcion);

    Result<Cargo, ErrorCredito> reembolsarAval(UsuarioId deudor, UsuarioId aval, Dinero monto, String referencia,
                                               String descripcion);

    /** CU-06: billetera apartará {@code porcentaje} % de cada cobro del deudor para la cuota de este préstamo. */
    Result<Void, ErrorCredito> configurarRetencion(UsuarioId usuarioId, int porcentaje, Long prestamoId);

    /** CU-06: el préstamo se pagó o se revocó el cargo; billetera deja de apartar. */
    Result<Void, ErrorCredito> desactivarRetencion(UsuarioId usuarioId, Long prestamoId);

    record Cargo(Long transaccionId, Dinero cobrado, Dinero deApartado, boolean nuevo) {}
}
