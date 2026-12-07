package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.RetiroRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.TransaccionRepositoryPort;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.Retiro;
import com.projects.kapikua_api.billetera.domain.model.Transaccion;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.evento.OperacionExternaActualizada;
import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/**
 * Fase 2 del retiro: lo completa (el monto sale del saldo y del tránsito con la transacción RETIRO) o lo revierte
 * (RN-37: el monto vuelve al saldo disponible). Lo usan la respuesta del banco, el despachador y la conciliación,
 * siempre dentro de una transacción y con el retiro bloqueado.
 */
@Component
class CierreRetiros {
    private static final Logger log = LoggerFactory.getLogger(CierreRetiros.class);

    private final BilleteraRepositoryPort billeteras;
    private final TransaccionRepositoryPort transacciones;
    private final RetiroRepositoryPort retiros;
    private final PublicadorTransacciones publicador;
    private final PublicadorEventos eventos;

    CierreRetiros(BilleteraRepositoryPort billeteras, TransaccionRepositoryPort transacciones,
                  RetiroRepositoryPort retiros, PublicadorTransacciones publicador, PublicadorEventos eventos) {
        this.billeteras = billeteras;
        this.transacciones = transacciones;
        this.retiros = retiros;
        this.publicador = publicador;
        this.eventos = eventos;
    }

    Result<Void, ErrorBilletera> completar(Retiro retiro, String referenciaBanco, OffsetDateTime ahora) {
        var abierto = retiro.marcarEnProceso(referenciaBanco);
        if (abierto instanceof Result.Err<Void, ErrorBilletera> err) return err;
        var billetera = billeteras.porId(retiro.getBilleteraId()).orElseThrow();
        return billetera.confirmarRetiro(retiro.getMonto()).map(ok -> {
            var guardada = billeteras.guardar(billetera);
            var transaccion = transacciones.registrar(Transaccion.retiro(guardada, retiro.getMonto(),
                    "RETIRO-" + retiro.getReferencia(), "Retiro a cuenta " + retiro.getCci().enmascarado(), ahora));
            retiro.completar(transaccion.id(), referenciaBanco, ahora);
            retiros.guardar(retiro);
            publicador.publicar(transaccion);
            return null;
        });
    }

    Result<Void, ErrorBilletera> revertir(Retiro retiro, String motivo, OffsetDateTime ahora) {
        var abierto = retiro.marcarEnProceso(null);
        if (abierto instanceof Result.Err<Void, ErrorBilletera> err) return err;
        var billetera = billeteras.porId(retiro.getBilleteraId()).orElseThrow();
        return billetera.revertirTransito(retiro.getMonto()).map(ok -> {
            billeteras.guardar(billetera);
            retiro.revertir(motivo, ahora);
            retiros.guardar(retiro);
            eventos.publicar(new OperacionExternaActualizada(retiro.getBilleteraId()));
            log.info("Retiro {} revertido: {}", retiro.getReferencia(), motivo);
            return null;
        });
    }
}
