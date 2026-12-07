package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.in.ConciliarUseCase;
import com.projects.kapikua_api.billetera.application.port.in.NotificacionesProveedorUseCase;
import com.projects.kapikua_api.billetera.application.port.out.CanalRecarga;
import com.projects.kapikua_api.billetera.application.port.out.CanalRetiro;
import com.projects.kapikua_api.billetera.application.port.out.ParametrosCanales;
import com.projects.kapikua_api.billetera.application.port.out.RecargaRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.RetiroRepositoryPort;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.Recarga;
import com.projects.kapikua_api.billetera.domain.model.Retiro;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * CU-19 – Conciliación diaria (ADR-06). Consulta a la red de recaudación y al banco el estado de las recargas y los
 * retiros del día y de los que no tienen estado final; acredita los depósitos no notificados, completa o revierte los
 * retiros según el banco, revierte los que pasaron el plazo sin confirmación (RN-37) y publica cada diferencia para
 * que Cumplimiento la registre como alerta. Cada operación se concilia en su propia transacción: un fallo no detiene
 * a las demás.
 */
@Service
public class ConciliacionService implements ConciliarUseCase {
    private static final Logger log = LoggerFactory.getLogger(ConciliacionService.class);
    private static final DateTimeFormatter DIA = DateTimeFormatter.BASIC_ISO_DATE;

    private enum Resultado { CONCILIADA, DIFERENCIA, PENDIENTE }

    private final RecargaRepositoryPort recargas;
    private final RetiroRepositoryPort retiros;
    private final CanalRecarga red;
    private final CanalRetiro banco;
    private final ParametrosCanales parametros;
    private final AcreditadorDepositos acreditador;
    private final CierreRetiros cierre;
    private final EjecutorTransaccional ejecutor;
    private final PublicadorEventos eventos;
    private final Clock clock;

    public ConciliacionService(RecargaRepositoryPort recargas, RetiroRepositoryPort retiros, CanalRecarga red,
                               CanalRetiro banco, ParametrosCanales parametros, AcreditadorDepositos acreditador,
                               CierreRetiros cierre, EjecutorTransaccional ejecutor, PublicadorEventos eventos,
                               Clock clock) {
        this.recargas = recargas;
        this.retiros = retiros;
        this.red = red;
        this.banco = banco;
        this.parametros = parametros;
        this.acreditador = acreditador;
        this.cierre = cierre;
        this.ejecutor = ejecutor;
        this.eventos = eventos;
        this.clock = clock;
    }

    @Override
    public ResumenConciliacion conciliar(LocalDate dia) {
        var zona = clock.getZone();
        var desde = dia.atStartOfDay(zona).toOffsetDateTime();
        var hasta = dia.plusDays(1).atStartOfDay(zona).toOffsetDateTime();
        var plazo = switch (parametros.horasConfirmacionRetiro(LocalDate.now(clock))) {
            case Result.Ok<Integer, ErrorBilletera> ok -> Duration.ofHours(ok.valor());
            case Result.Err<Integer, ErrorBilletera> err -> Duration.ofHours(24);
        };
        int revisadas = 0, diferencias = 0, pendientes = 0;
        for (var id : recargas.paraConciliar(desde, hasta)) {
            var r = conciliarCon(() -> conciliarRecarga(id));
            revisadas++;
            if (r == Resultado.DIFERENCIA) diferencias++;
            if (r == Resultado.PENDIENTE) pendientes++;
        }
        for (var id : retiros.paraConciliar(desde, hasta)) {
            var r = conciliarCon(() -> conciliarRetiro(id, plazo));
            revisadas++;
            if (r == Resultado.DIFERENCIA) diferencias++;
            if (r == Resultado.PENDIENTE) pendientes++;
        }
        var resumen = new ResumenConciliacion(dia, revisadas, diferencias, pendientes);
        log.info("Conciliación del {}: {} operaciones, {} diferencias, {} pendientes", dia, revisadas, diferencias,
                pendientes);
        return resumen;
    }

    private Resultado conciliarCon(java.util.function.Supplier<Resultado> paso) {
        try {
            return ejecutor.ejecutar(paso);
        } catch (RuntimeException e) {
            log.error("No se pudo conciliar una operación; queda para la siguiente ejecución", e);
            return Resultado.PENDIENTE;
        }
    }

    // ---------------------------------------------------------------- Recargas

    private Resultado conciliarRecarga(Long id) {
        var recarga = recargas.porId(id).orElseThrow();
        var ahora = OffsetDateTime.now(clock);
        var consulta = red.consultarEstado(recarga.getReferencia());
        if (consulta.isEmpty()) {
            if (!recarga.estaPendiente()) return Resultado.CONCILIADA;
            diferencia(recarga, "La red de recaudación no respondió; la recarga queda pendiente.", ahora);
            return Resultado.PENDIENTE;
        }
        var pago = consulta.get();
        if (pago.pagado()) {
            if (recarga.getReferenciaProveedor() != null) {
                if (Objects.equals(recarga.getReferenciaProveedor(), pago.referenciaProveedor())) return Resultado.CONCILIADA;
                diferencia(recarga, "La red informa el depósito " + pago.referenciaProveedor()
                        + " pero la recarga registra " + recarga.getReferenciaProveedor() + ".", ahora);
                return Resultado.DIFERENCIA;
            }
            if (pago.monto() != null && !pago.monto().equals(recarga.getMonto())) {
                diferencia(recarga, "La red informa un depósito de " + pago.monto() + " para una recarga de "
                        + recarga.getMonto() + "; no se acredita.", ahora);
                return Resultado.DIFERENCIA;
            }
            return switch (acreditador.registrar(recarga, pago.referenciaProveedor(), ahora)) {
                case Result.Ok<NotificacionesProveedorUseCase.Resultado, ErrorBilletera> ok -> {
                    diferencia(recarga, ok.valor() == NotificacionesProveedorUseCase.Resultado.ACREDITADA
                            ? "Depósito pagado sin notificación: se acreditó " + recarga.getMonto() + "."
                            : "Depósito pagado sin notificación que supera el saldo máximo: queda por devolver.", ahora);
                    yield Resultado.DIFERENCIA;
                }
                case Result.Err<NotificacionesProveedorUseCase.Resultado, ErrorBilletera> err -> {
                    diferencia(recarga, "Depósito pagado que no se pudo acreditar: " + err.error().mensaje(), ahora);
                    yield Resultado.DIFERENCIA;
                }
            };
        }
        if ("CONFIRMADA".equals(recarga.getEstado())) {
            diferencia(recarga, "La recarga está confirmada pero la red no registra el pago.", ahora);
            return Resultado.DIFERENCIA;
        }
        if (recarga.estaPendiente()) {
            if (!recarga.estaVencidaEn(ahora)) return Resultado.PENDIENTE;
            recarga.vencer(ahora);
            recargas.guardar(recarga);
        }
        return Resultado.CONCILIADA;
    }

    private void diferencia(Recarga r, String detalle, OffsetDateTime ahora) {
        eventos.publicar(new DiferenciaConciliacion(r.getBilleteraId(),
                "REC-" + r.getId() + "-" + ahora.atZoneSameInstant(clock.getZone()).toLocalDate().format(DIA),
                "Recarga " + r.getCodigoPago() + " de " + r.getMonto() + ": " + detalle, ahora));
    }

    // ---------------------------------------------------------------- Retiros

    private Resultado conciliarRetiro(Long id, Duration plazo) {
        var retiro = retiros.bloquear(id).orElseThrow();
        var ahora = OffsetDateTime.now(clock);
        var consulta = banco.consultarEstado(retiro.getReferencia());
        if (retiro.estaAbierto()) {
            if (consulta.isPresent() && consulta.get().completada()) {
                return cerrar(retiro, cierre.completar(retiro, consulta.get().referenciaBanco(), ahora),
                        "El banco confirmó el retiro sin notificarlo: se completó.", ahora);
            }
            if (consulta.isPresent() && consulta.get().rechazada()) {
                var motivo = consulta.get().motivo() == null ? "El banco rechazó el retiro" : consulta.get().motivo();
                return cerrar(retiro, cierre.revertir(retiro, motivo, ahora),
                        "El banco rechazó el retiro sin notificarlo: se revirtió.", ahora);
            }
            if (retiro.sinConfirmarDespuesDe(plazo, ahora)) {
                return cerrar(retiro, cierre.revertir(retiro, "Sin confirmación del banco en "
                                + plazo.toHours() + " horas", ahora),
                        "Sin confirmación del banco en " + plazo.toHours() + " horas: se revirtió (RN-37).", ahora);
            }
            if (consulta.isEmpty()) diferencia(retiro, "El banco no respondió; el retiro sigue en curso.", ahora);
            return Resultado.PENDIENTE;
        }
        if (consulta.isEmpty()) {
            diferencia(retiro, "El banco no respondió a la consulta del retiro " + retiro.getEstado() + ".", ahora);
            return Resultado.DIFERENCIA;
        }
        var enBanco = consulta.get();
        var completado = "COMPLETADO".equals(retiro.getEstado());
        if (completado && !enBanco.completada()) {
            diferencia(retiro, "El retiro está completado pero el banco no registra el abono.", ahora);
            return Resultado.DIFERENCIA;
        }
        if (!completado && enBanco.completada()) {
            diferencia(retiro, "El retiro está revertido pero el banco registra el abono: revisar de inmediato.", ahora);
            return Resultado.DIFERENCIA;
        }
        return Resultado.CONCILIADA;
    }

    private Resultado cerrar(Retiro retiro, Result<Void, ErrorBilletera> cierre, String detalle, OffsetDateTime ahora) {
        if (cierre instanceof Result.Err<Void, ErrorBilletera> err) {
            diferencia(retiro, "No se pudo cerrar el retiro: " + err.error().mensaje(), ahora);
            return Resultado.DIFERENCIA;
        }
        diferencia(retiro, detalle, ahora);
        return Resultado.DIFERENCIA;
    }

    private void diferencia(Retiro r, String detalle, OffsetDateTime ahora) {
        eventos.publicar(new DiferenciaConciliacion(r.getBilleteraId(),
                "RET-" + r.getId() + "-" + ahora.atZoneSameInstant(clock.getZone()).toLocalDate().format(DIA),
                "Retiro de " + r.getMonto() + " a " + r.getCci().enmascarado() + ": " + detalle, ahora));
    }
}
