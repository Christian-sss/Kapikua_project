package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.EntidadFinanciera;
import com.projects.kapikua_api.credito.client.OperacionesBilletera;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.model.CambioEstado;
import com.projects.kapikua_api.credito.model.Prestamo;
import com.projects.kapikua_api.credito.repository.OfertaRepository;
import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import com.projects.kapikua_api.shared.puerto.Notificador;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Saga del desembolso (CU-10), orquestada por créditos. Reemplaza la transacción única que abonaba en la billetera:
 * <ol>
 *     <li>{@code AceptacionService} acepta la oferta y crea el préstamo PENDIENTE_DESEMBOLSO (transacción local 1).</li>
 *     <li>Aquí se pide el abono a billetera-service ({@code POST /internal/desembolsos}) con la referencia
 *     {@code DES-{codigoCredito}}.</li>
 *     <li>Si abona, en la transacción local 2 el préstamo pasa a VIGENTE con su cronograma, se configura la retención
 *     en billetera y se publica {@code PrestamoDesembolsado}.</li>
 *     <li>Si billetera no responde, el préstamo sigue PENDIENTE_DESEMBOLSO y {@link #reintentarPendientes()} (cada
 *     minuto) vuelve a pedir el abono con la misma referencia: billetera no lo duplica.</li>
 *     <li>Si billetera lo rechaza, el préstamo pasa a ANULADO, se libera al aval, se avisa la anulación a la
 *     Financiera (compensación) y se informa al cliente.</li>
 * </ol>
 * Si dos intentos coinciden (el del cliente y la tarea), el control de versión del préstamo deja que gane uno y el
 * otro solo lee cómo quedó.
 */
@Component
public class SagaDesembolso {
    private static final Logger log = LoggerFactory.getLogger(SagaDesembolso.class);
    private static final String RECHAZO_SIN_DETALLE = "billetera rechazó el abono.";

    public enum Estado { DESEMBOLSADO, PENDIENTE, ANULADO }

    /** Cómo quedó el préstamo; {@code motivo}: por qué se anuló (solo con ANULADO). */
    public record Avance(Estado estado, String motivo) {}

    private final PrestamoRepository prestamos;
    private final OfertaRepository ofertas;
    private final OperacionesBilletera billetera;
    private final EntidadFinanciera entidad;
    private final PublicadorCredito publicador;
    private final Notificador notificador;
    private final EjecutorTransaccional ejecutor;
    private final Clock clock;

    SagaDesembolso(PrestamoRepository prestamos, OfertaRepository ofertas, OperacionesBilletera billetera,
                   EntidadFinanciera entidad, PublicadorCredito publicador, Notificador notificador,
                   EjecutorTransaccional ejecutor, Clock clock) {
        this.prestamos = prestamos;
        this.ofertas = ofertas;
        this.billetera = billetera;
        this.entidad = entidad;
        this.publicador = publicador;
        this.notificador = notificador;
        this.ejecutor = ejecutor;
        this.clock = clock;
    }

    /** Pasos 2 a 5 para un préstamo: pide el abono y confirma, lo deja pendiente o compensa. */
    public Avance avanzar(Long prestamoId) {
        var p = prestamos.porId(prestamoId).orElseThrow();
        if (!p.estaPendienteDeDesembolso()) return comoQuedo(p);
        var abono = billetera.acreditarDesembolso(p.getUsuarioId(), p.getMonto(), p.referenciaDesembolso(),
                "Desembolso del crédito " + p.getCodigoCreditoEfa());
        return switch (abono) {
            case Result.Ok<Long, ErrorCredito> ok -> confirmar(prestamoId);
            case Result.Err<Long, ErrorCredito>(ErrorCredito.BilleteraNoDisponible error) -> {
                log.warn("Billetera no respondió al desembolso del crédito {}: queda pendiente y se reintentará",
                        p.getCodigoCreditoEfa());
                yield new Avance(Estado.PENDIENTE, null);
            }
            case Result.Err<Long, ErrorCredito>(var error) -> anular(prestamoId, error.mensaje());
        };
    }

    /** Paso 4: la tarea de cada minuto reintenta, con la misma referencia, los desembolsos que siguen pendientes. */
    public int reintentarPendientes() {
        var resueltos = 0;
        for (var id : prestamos.idsPendientesDeDesembolso()) {
            try {
                if (avanzar(id).estado() != Estado.PENDIENTE) resueltos++;
            } catch (RuntimeException e) {
                log.error("No se pudo reintentar el desembolso del préstamo {}", id, e);
            }
        }
        return resueltos;
    }

    /** Paso 3 (transacción local 2): VIGENTE con su cronograma, retención configurada y PrestamoDesembolsado. */
    private Avance confirmar(Long prestamoId) {
        try {
            return ejecutor.ejecutar(() -> {
                var p = prestamos.porId(prestamoId).orElseThrow();
                if (!p.estaPendienteDeDesembolso()) return comoQuedo(p);
                var oferta = ofertas.porId(p.getOfertaId()).orElseThrow();
                exigir(p.confirmarDesembolso(oferta, OffsetDateTime.now(clock), clock.getZone()));
                var desembolsado = prestamos.guardar(p);
                configurarRetencion(desembolsado);
                publicador.desembolsado(desembolsado);
                return new Avance(Estado.DESEMBOLSADO, null);
            });
        } catch (OptimisticLockingFailureException e) {
            return comoQuedo(prestamos.porId(prestamoId).orElseThrow());
        }
    }

    /**
     * Paso 5: ANULADO y aval liberado (transacción local); después, la compensación con la Financiera y el aviso al
     * cliente. Solo compensa el intento que anuló.
     */
    private Avance anular(Long prestamoId, String motivo) {
        Prestamo anulado;
        try {
            anulado = ejecutor.ejecutar(() -> {
                var p = prestamos.porId(prestamoId).orElseThrow();
                if (!p.estaPendienteDeDesembolso()) return null;
                var ahora = OffsetDateTime.now(clock);
                exigir(p.anular("Billetera rechazó el abono: " + motivo, ahora));
                var guardado = prestamos.guardar(p);
                var oferta = ofertas.porId(p.getOfertaId()).orElseThrow();
                if (oferta.avalAceptadoOActivo().isPresent()) {
                    oferta.liberarAval(ahora);
                    ofertas.guardar(oferta);
                }
                return guardado;
            });
        } catch (OptimisticLockingFailureException e) {
            anulado = null;
        }
        if (anulado == null) return comoQuedo(prestamos.porId(prestamoId).orElseThrow());
        log.warn("Desembolso del crédito {} anulado: {}", anulado.getCodigoCreditoEfa(), motivo);
        if (entidad.anularDesembolso(anulado.getCodigoCreditoEfa(), motivo) instanceof Result.Err<Void, ErrorCredito> err) {
            log.error("Conciliar: no se avisó a la entidad aliada la anulación del crédito {} ({})",
                    anulado.getCodigoCreditoEfa(), err.error().mensaje());
        }
        notificador.notificar(anulado.getUsuarioId(), Notificador.Aviso.CREDITO);
        return new Avance(Estado.ANULADO, motivo);
    }

    /**
     * CU-06: billetera apartará el porcentaje autorizado de cada cobro, en la misma transacción del cobro. Si no
     * responde, el desembolso sigue: aplicarRetencion aparta lo que falte al recibir cada {@code CobroRecibido}.
     */
    private void configurarRetencion(Prestamo p) {
        if (billetera.configurarRetencion(p.getUsuarioId(), p.getPorcentajeRetencion(), p.getId())
                instanceof Result.Err<Void, ErrorCredito> err) {
            log.warn("No se pudo configurar la retención del préstamo {}: {}", p.getId(), err.error().mensaje());
        }
    }

    private static Avance comoQuedo(Prestamo p) {
        if (p.estaPendienteDeDesembolso()) return new Avance(Estado.PENDIENTE, null);
        if (p.getEstado().equals("ANULADO")) return new Avance(Estado.ANULADO, RECHAZO_SIN_DETALLE);
        return new Avance(Estado.DESEMBOLSADO, null);
    }

    private static void exigir(Result<CambioEstado, ErrorCredito> cambio) {
        if (cambio instanceof Result.Err<CambioEstado, ErrorCredito> err) throw new IllegalStateException(err.error().mensaje());
    }
}
