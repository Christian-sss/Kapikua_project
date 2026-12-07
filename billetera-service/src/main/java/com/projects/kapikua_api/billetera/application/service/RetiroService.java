package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.in.DespacharOrdenesUseCase;
import com.projects.kapikua_api.billetera.application.port.in.DetalleRetiro;
import com.projects.kapikua_api.billetera.application.port.in.NotificacionesBancoUseCase;
import com.projects.kapikua_api.billetera.application.port.in.RetirarUseCase;
import com.projects.kapikua_api.billetera.application.port.out.BandejaSalidaPort;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.CanalRetiro;
import com.projects.kapikua_api.billetera.application.port.out.CuentaDestinoRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.ParametrosTopes;
import com.projects.kapikua_api.billetera.application.port.out.RetiroRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.TransaccionRepositoryPort;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.CuentaDestino;
import com.projects.kapikua_api.billetera.domain.model.Recarga;
import com.projects.kapikua_api.billetera.domain.model.Retiro;
import com.projects.kapikua_api.billetera.domain.model.TiposTransaccion;
import com.projects.kapikua_api.billetera.domain.service.TopesSBS;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.OperacionExternaActualizada;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * CU-18 – Retirar saldo, en dos fases (ADR-03). Fase 1, en una sola transacción: el monto pasa a tránsito, se registra
 * el Retiro SOLICITADO y se escribe la orden en la bandeja de salida. El despachador envía la orden al banco y
 * reintenta con la misma referencia; la respuesta firmada del banco completa o revierte el retiro (fase 2, RN-37).
 */
@Service
public class RetiroService implements RetirarUseCase, DespacharOrdenesUseCase, NotificacionesBancoUseCase {
    private static final Logger log = LoggerFactory.getLogger(RetiroService.class);
    private static final int ORDENES_POR_VUELTA = 20;
    private static final Duration ESPERA_INICIAL = Duration.ofSeconds(5);
    private static final Duration ESPERA_MAXIMA = Duration.ofMinutes(15);

    private final BilleteraRepositoryPort billeteras;
    private final TransaccionRepositoryPort transacciones;
    private final RetiroRepositoryPort retiros;
    private final CuentaDestinoRepositoryPort cuentas;
    private final BandejaSalidaPort bandeja;
    private final CanalRetiro banco;
    private final ParametrosTopes topes;
    private final CodigoUnSoloUso codigos;
    private final EjecutorTransaccional ejecutor;
    private final PublicadorEventos eventos;
    private final VigenciaFirma vigenciaFirma;
    private final CierreRetiros cierre;
    private final Clock clock;

    public RetiroService(BilleteraRepositoryPort billeteras, TransaccionRepositoryPort transacciones,
                         RetiroRepositoryPort retiros, CuentaDestinoRepositoryPort cuentas, BandejaSalidaPort bandeja,
                         CanalRetiro banco, ParametrosTopes topes, CodigoUnSoloUso codigos,
                         EjecutorTransaccional ejecutor, PublicadorEventos eventos,
                         VigenciaFirma vigenciaFirma, CierreRetiros cierre, Clock clock) {
        this.billeteras = billeteras;
        this.transacciones = transacciones;
        this.retiros = retiros;
        this.cuentas = cuentas;
        this.bandeja = bandeja;
        this.banco = banco;
        this.topes = topes;
        this.codigos = codigos;
        this.ejecutor = ejecutor;
        this.eventos = eventos;
        this.vigenciaFirma = vigenciaFirma;
        this.cierre = cierre;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- Fase 1: el cliente pide el retiro

    @Override
    public Result<Dinero, ErrorBilletera> maximo(UsuarioId usuarioId) {
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        var b = billetera.get();
        return b.validarSalida().flatMap(ok -> topes.topesVigentes(LocalDate.now(clock))).map(t ->
                b.saldoDisponible().menorQue(t.porOperacion()) ? b.saldoDisponible() : t.porOperacion());
    }

    @Override
    public Result<PreparacionRetiro, ErrorBilletera> preparar(UsuarioId usuarioId, Dinero monto, String referencia) {
        if (!Recarga.referenciaValida(referencia)) return Result.err(new ErrorBilletera.ReferenciaInvalida());
        return validar(usuarioId, monto).map(p -> new PreparacionRetiro(monto, p.cuenta().cci().enmascarado(),
                p.cuenta().banco(), referencia, codigos.generar(usuarioId, CodigoUnSoloUso.Proposito.RETIRO,
                detalle(p.cuenta(), monto, referencia))));
    }

    @Override
    public Result<Long, ErrorBilletera> retirar(UsuarioId usuarioId, Dinero monto, String referencia, String codigo) {
        if (!Recarga.referenciaValida(referencia)) return Result.err(new ErrorBilletera.ReferenciaInvalida());
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        var existente = retiros.porReferencia(referencia);
        if (existente.isPresent()) {
            return existente.get().getBilleteraId().equals(billetera.get().getId())
                    ? Result.ok(existente.get().getId()) : Result.err(new ErrorBilletera.ReferenciaInvalida());
        }
        var cuenta = cuentas.deBilletera(billetera.get().getId());
        if (cuenta.isEmpty()) return Result.err(new ErrorBilletera.SinCuentaDestino());
        var validacion = codigos.validar(usuarioId, CodigoUnSoloUso.Proposito.RETIRO,
                detalle(cuenta.get(), monto, referencia), codigo);
        if (validacion instanceof Result.Err<Void, CodigoUnSoloUso.CodigoError> err) {
            return Result.err(new ErrorBilletera.CodigoNoValido(err.error().mensaje()));
        }
        return ejecutor.ejecutarResultado(() -> validar(usuarioId, monto).flatMap(p ->
                p.billetera().pasarATransito(monto).map(ok -> {
                    var ahora = OffsetDateTime.now(clock);
                    billeteras.guardar(p.billetera());
                    var retiro = retiros.guardar(Retiro.solicitar(p.billetera().getId(), p.cuenta(), monto,
                            referencia, ahora));
                    bandeja.encolar(retiro.getId(), ahora);
                    eventos.publicar(new OperacionExternaActualizada(p.billetera().getId()));
                    return retiro.getId();
                })));
    }

    @Override
    public Optional<DetalleRetiro> detalle(UsuarioId usuarioId, Long retiroId) {
        return billeteras.porUsuario(usuarioId).flatMap(b -> retiros.porId(retiroId)
                .filter(r -> r.getBilleteraId().equals(b.getId()))
                .map(r -> new DetalleRetiro(r.getId(), r.getMonto(), r.getCci().enmascarado(), r.getEstado(),
                        r.getMotivo(), r.getFecha(), r.getFechaCierre(), r.getTransaccionId())));
    }

    private record Preparado(Billetera billetera, CuentaDestino cuenta) {}

    private Result<Preparado, ErrorBilletera> validar(UsuarioId usuarioId, Dinero monto) {
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        var b = billetera.get();
        var cuenta = cuentas.deBilletera(b.getId());
        if (cuenta.isEmpty()) return Result.err(new ErrorBilletera.SinCuentaDestino());
        var mes = PeriodoMensual.actual(clock);
        return topes.topesVigentes(LocalDate.now(clock))
                .flatMap(t -> TopesSBS.validar(TiposTransaccion.RETIRO, b,
                        monto, transacciones.acumulado(b.getId(), mes.desde(), mes.hasta()), t))
                .map(ok -> new Preparado(b, cuenta.get()));
    }

    private static String detalle(CuentaDestino cuenta, Dinero monto, String referencia) {
        return cuenta.cci().numero() + "|" + monto.valor().toPlainString() + "|" + referencia;
    }

    // ---------------------------------------------------------------- Despachador de la bandeja de salida

    @Override
    public int despachar() {
        var ahora = OffsetDateTime.now(clock);
        var enviadas = 0;
        for (var ordenId : bandeja.listas(ahora, ORDENES_POR_VUELTA)) {
            try {
                if (ejecutor.ejecutar(() -> despacharUna(ordenId))) enviadas++;
            } catch (RuntimeException e) {
                log.error("No se pudo despachar la orden {}", ordenId, e);
            }
        }
        return enviadas;
    }

    private boolean despacharUna(Long ordenId) {
        var tomada = bandeja.tomar(ordenId);
        if (tomada.isEmpty()) return false;
        var orden = tomada.get();
        var retiro = retiros.bloquear(orden.retiroId())
                .orElseThrow(() -> new IllegalStateException("Orden sin retiro: " + orden.retiroId()));
        if (!retiro.estaAbierto()) {
            bandeja.marcarEnviada(orden.id());
            return false;
        }
        var ahora = OffsetDateTime.now(clock);
        switch (banco.enviarOrden(new CanalRetiro.OrdenRetiro(retiro.getReferencia(), retiro.getCci(),
                retiro.getMonto()))) {
            case CanalRetiro.RespuestaOrden.Aceptada a -> {
                retiro.marcarEnProceso(a.referenciaBanco());
                retiros.guardar(retiro);
                bandeja.marcarEnviada(orden.id());
                eventos.publicar(new OperacionExternaActualizada(retiro.getBilleteraId()));
            }
            case CanalRetiro.RespuestaOrden.Rechazada r -> {
                cierre.revertir(retiro, r.motivo(), ahora);
                bandeja.marcarFallida(orden.id(), r.motivo());
            }
            case CanalRetiro.RespuestaOrden.SinRespuesta s -> {
                var intentos = orden.intentos() + 1;
                bandeja.reprogramar(orden.id(), intentos, ahora.plus(espera(intentos)), s.detalle());
                log.info("Retiro {}: el banco no respondió (intento {})", retiro.getReferencia(), intentos);
            }
        }
        return true;
    }

    /** Espera creciente entre reintentos: 5 s, 10 s, 20 s... hasta 15 minutos. */
    static Duration espera(int intentos) {
        var espera = ESPERA_INICIAL;
        for (int i = 1; i < intentos && espera.compareTo(ESPERA_MAXIMA) < 0; i++) espera = espera.multipliedBy(2);
        return espera.compareTo(ESPERA_MAXIMA) > 0 ? ESPERA_MAXIMA : espera;
    }

    // ---------------------------------------------------------------- Fase 2: respuesta del banco

    @Override
    @Transactional
    public Result<Resultado, ErrorBilletera> retiroInformado(InformeRetiro informe, Instant firmadoEn) {
        var vigencia = vigenciaFirma.verificar(firmadoEn);
        if (vigencia instanceof Result.Err<Void, ErrorBilletera> err) return Result.err(err.error());
        var encontrado = Recarga.referenciaValida(informe.referencia())
                ? retiros.porReferencia(informe.referencia()) : Optional.<Retiro>empty();
        if (encontrado.isEmpty()) return Result.err(new ErrorBilletera.RetiroNoEncontrado());
        var retiro = retiros.bloquear(encontrado.get().getId()).orElseThrow();
        if (!retiro.estaAbierto()) return Result.ok(Resultado.YA_PROCESADA);

        var ahora = OffsetDateTime.now(clock);
        if (!informe.completado()) {
            var motivo = informe.motivo() == null ? "El banco rechazó el retiro" : informe.motivo();
            return cierre.revertir(retiro, motivo, ahora).map(ok -> Resultado.REVERTIDO);
        }
        return cierre.completar(retiro, informe.referenciaBanco(), ahora).map(ok -> Resultado.COMPLETADO);
    }
}
