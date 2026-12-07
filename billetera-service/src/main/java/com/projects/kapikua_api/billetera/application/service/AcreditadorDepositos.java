package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.in.NotificacionesProveedorUseCase.Resultado;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.ParametrosTopes;
import com.projects.kapikua_api.billetera.application.port.out.RecargaRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.TransaccionRepositoryPort;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.Recarga;
import com.projects.kapikua_api.billetera.domain.model.Transaccion;
import com.projects.kapikua_api.shared.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/**
 * Acredita el depósito de una recarga, ya sea que llegue en la notificación firmada (CU-17) o lo encuentre la
 * conciliación (CU-19). Si superaría el saldo máximo, no se acredita y queda por devolver (RN-34). Debe llamarse
 * dentro de una transacción.
 */
@Component
class AcreditadorDepositos {
    private static final Logger log = LoggerFactory.getLogger(AcreditadorDepositos.class);

    private final BilleteraRepositoryPort billeteras;
    private final TransaccionRepositoryPort transacciones;
    private final RecargaRepositoryPort recargas;
    private final ParametrosTopes topes;
    private final PublicadorTransacciones publicador;

    AcreditadorDepositos(BilleteraRepositoryPort billeteras, TransaccionRepositoryPort transacciones,
                         RecargaRepositoryPort recargas, ParametrosTopes topes, PublicadorTransacciones publicador) {
        this.billeteras = billeteras;
        this.transacciones = transacciones;
        this.recargas = recargas;
        this.topes = topes;
        this.publicador = publicador;
    }

    Result<Resultado, ErrorBilletera> registrar(Recarga recarga, String referenciaProveedor, OffsetDateTime ahora) {
        var admite = recarga.admiteDeposito();
        if (admite instanceof Result.Err<Void, ErrorBilletera> err) return Result.err(err.error());
        var billetera = billeteras.porId(recarga.getBilleteraId())
                .orElseThrow(() -> new IllegalStateException("Recarga sin billetera: " + recarga.getId()));
        return topes.topesVigentes(ahora.toLocalDate()).flatMap(t ->
                switch (billetera.acreditar(recarga.getMonto(), t.saldoMaximo(), false)) {
                    case Result.Ok<Void, ErrorBilletera> ok -> acreditar(recarga, billetera, referenciaProveedor, ahora);
                    case Result.Err<Void, ErrorBilletera> noCabe ->
                            paraDevolver(recarga, referenciaProveedor, noCabe.error(), ahora);
                });
    }

    private Result<Resultado, ErrorBilletera> acreditar(Recarga recarga, Billetera billetera, String referenciaProveedor,
                                                       OffsetDateTime ahora) {
        var guardada = billeteras.guardar(billetera);
        var transaccion = transacciones.registrar(Transaccion.recarga(guardada, recarga.getMonto(),
                "RECARGA-" + recarga.getReferencia(), "Recarga con código " + recarga.getCodigoPago(), ahora));
        return recarga.confirmar(transaccion.id(), referenciaProveedor, ahora).map(ok -> {
            recargas.guardar(recarga);
            publicador.publicar(transaccion);
            return Resultado.ACREDITADA;
        });
    }

    private Result<Resultado, ErrorBilletera> paraDevolver(Recarga recarga, String referenciaProveedor,
                                                          ErrorBilletera motivo, OffsetDateTime ahora) {
        log.warn("Recarga {}: el depósito {} no se acredita ({}) y queda por devolver", recarga.getId(),
                referenciaProveedor, motivo.codigo());
        return recarga.registrarParaDevolucion(referenciaProveedor, ahora).map(ok -> {
            recargas.guardar(recarga);
            return Resultado.POR_DEVOLVER;
        });
    }
}
