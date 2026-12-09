package com.projects.kapikua_api.asistente.application.service;

import com.projects.kapikua_api.asistente.application.port.out.BorradorRepositoryPort;
import com.projects.kapikua_api.asistente.application.port.out.DatosClienteConsulta;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.asistente.domain.model.DatosCuenta;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Tarjeta;
import com.projects.kapikua_api.asistente.domain.service.Tarjetas;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * Convierte la acción que entendió el modelo en el componente fijo: consulta (solo lectura, con el usuario del JWT) lo
 * que haga falta y, si la acción prepara una operación, guarda el borrador. Nunca ejecuta la operación.
 */
class PreparadorDeRespuestas {
    private final DatosClienteConsulta datos;
    private final BorradorRepositoryPort borradores;

    PreparadorDeRespuestas(DatosClienteConsulta datos, BorradorRepositoryPort borradores) {
        this.datos = datos;
        this.borradores = borradores;
    }

    /** {@code null} si la acción no lleva componente (conversación general). */
    Tarjeta tarjeta(UsuarioId usuario, Interpretacion i, OffsetDateTime ahora) {
        return switch (i.accion()) {
            case CONSULTAR_SALDO -> o(datos.billetera(usuario)).map(Tarjetas::saldo)
                    .orElseGet(() -> Tarjetas.sinDatos("Tu saldo", "/billetera", "Ir a mi billetera"));
            case VER_MOVIMIENTOS -> o(datos.billetera(usuario)).map(Tarjetas::movimientos)
                    .orElseGet(() -> Tarjetas.sinDatos("Tus últimos movimientos", "/billetera", "Ir a mi billetera"));
            case CONSULTAR_PRESTAMO -> o(datos.prestamo(usuario)).map(Tarjetas::prestamo)
                    .orElseGet(() -> Tarjetas.sinDatos("Tu préstamo", "/credito/prestamo", "Ver mi préstamo"));
            case CONSULTAR_NIVEL -> o(datos.nivel(usuario)).map(Tarjetas::nivel)
                    .orElseGet(() -> Tarjetas.sinDatos("Tu nivel de crédito", "/nivel", "Ver mi nivel"));
            case PAGAR_CUOTA -> pagoCuota(usuario, i, ahora);
            case TRANSFERIR -> Tarjetas.transferencia(guardar(usuario, i, ahora), o(datos.billetera(usuario)));
            case RETIRAR -> Tarjetas.retiro(guardar(usuario, i, ahora), o(datos.billetera(usuario)));
            case RECARGAR -> Tarjetas.recarga(guardar(usuario, i, ahora));
            case SIMULAR_CREDITO -> Tarjetas.simulacion(guardar(usuario, i, ahora), o(datos.nivel(usuario)));
            case CONVERSAR -> null;
        };
    }

    /** Sin préstamo o sin cuota pendiente no se prepara nada: se muestra el estado del préstamo. */
    private Tarjeta pagoCuota(UsuarioId usuario, Interpretacion i, OffsetDateTime ahora) {
        var prestamo = datos.prestamo(usuario);
        if (!(prestamo instanceof Result.Ok<Optional<DatosCuenta.Prestamo>, ErrorAsistente> ok)) {
            return Tarjetas.sinDatos("Pago de cuota", "/credito/prestamo", "Ver mi préstamo");
        }
        var cuota = ok.valor().flatMap(DatosCuenta.Prestamo::proximaPendiente);
        if (cuota.isEmpty()) return Tarjetas.prestamo(ok.valor());
        var borrador = guardar(usuario, new Interpretacion(i.accion(), cuota.get().pendiente(), null, null), ahora);
        return Tarjetas.pagoCuota(cuota.get(), borrador);
    }

    private Borrador guardar(UsuarioId usuario, Interpretacion i, OffsetDateTime ahora) {
        var borrador = Borrador.preparar(usuario, i, ahora);
        borradores.guardar(borrador);
        return borrador;
    }

    private static <T> Optional<T> o(Result<T, ErrorAsistente> r) {
        return r instanceof Result.Ok<T, ErrorAsistente> ok ? Optional.ofNullable(ok.valor()) : Optional.empty();
    }
}
