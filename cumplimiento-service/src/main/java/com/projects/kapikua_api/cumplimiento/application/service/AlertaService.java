package com.projects.kapikua_api.cumplimiento.application.service;

import com.projects.kapikua_api.cumplimiento.application.port.in.AtenderAlertaUseCase;
import com.projects.kapikua_api.cumplimiento.application.port.in.ConsultarAlertasUseCase;
import com.projects.kapikua_api.cumplimiento.application.port.in.ConsultarParametrosVigentesUseCase;
import com.projects.kapikua_api.cumplimiento.application.port.in.RegistrarAlertaUseCase;
import com.projects.kapikua_api.cumplimiento.application.port.out.AlertaRepositoryPort;
import com.projects.kapikua_api.cumplimiento.application.port.out.DatosClientePort;
import com.projects.kapikua_api.cumplimiento.application.port.out.SupervisionBilleteraPort;
import com.projects.kapikua_api.cumplimiento.application.port.in.Cliente;
import com.projects.kapikua_api.cumplimiento.application.port.in.DetalleAlerta;
import com.projects.kapikua_api.cumplimiento.application.port.in.ResumenAlerta;
import com.projects.kapikua_api.cumplimiento.domain.error.ErrorCumplimiento;
import com.projects.kapikua_api.cumplimiento.domain.model.Alerta;
import com.projects.kapikua_api.cumplimiento.domain.model.EstadoAlerta;
import com.projects.kapikua_api.cumplimiento.domain.model.OperacionObservada;
import com.projects.kapikua_api.cumplimiento.domain.service.ReglasOperacionesInusuales;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.cumplimiento.domain.model.ReglaAlerta;
import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Alertas de operaciones inusuales: se generan al registrar una operación y las revisa el Administrador. */
@Service
public class AlertaService implements RegistrarAlertaUseCase, ConsultarAlertasUseCase, AtenderAlertaUseCase {
    private static final Set<String> TIPOS_OBSERVADOS = Set.of("TRANSFERENCIA", "PAGO_NEGOCIO");
    private static final Cliente DESCONOCIDO = new Cliente("—", "—");

    private final AlertaRepositoryPort alertas;
    private final SupervisionBilleteraPort billetera;
    private final DatosClientePort datos;
    private final ConsultarParametrosVigentesUseCase parametros;
    private final EjecutorTransaccional ejecutor;
    private final Clock clock;

    public AlertaService(AlertaRepositoryPort alertas, SupervisionBilleteraPort billetera, DatosClientePort datos,
                         ConsultarParametrosVigentesUseCase parametros, EjecutorTransaccional ejecutor, Clock clock) {
        this.alertas = alertas;
        this.billetera = billetera;
        this.datos = datos;
        this.parametros = parametros;
        this.ejecutor = ejecutor;
        this.clock = clock;
    }

    /** Evalúa las reglas sobre una operación recién registrada. Devuelve cuántas alertas nuevas generó. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int evaluar(TransaccionRegistrada operacion) {
        if ("RETIRO".equals(operacion.tipo())) return evaluarRetiro(operacion);
        if (!TIPOS_OBSERVADOS.contains(operacion.tipo())) return 0;
        var billeteraId = operacion.billeteraOrigenId();
        if (billeteraId == null) return 0;

        var actual = new OperacionObservada(operacion.transaccionId(), operacion.tipo(), operacion.monto(), operacion.fecha());
        var ultimas = new ArrayList<OperacionObservada>();
        for (var o : billetera.operaciones(billeteraId,
                operacion.fecha().minus(ReglasOperacionesInusuales.VENTANA_FRACCIONAMIENTO), operacion.fecha().plusSeconds(1))) {
            if (!o.transaccionId().equals(actual.transaccionId())) ultimas.add(o);
        }
        ultimas.add(actual);

        var tope = parametros.topePorOperacion(operacion.fecha().atZoneSameInstant(clock.getZone()).toLocalDate());
        var detectadas = ReglasOperacionesInusuales.evaluar(actual, ultimas, tope, alertas.ultimasPorRegla(billeteraId));
        int nuevas = 0;
        for (var d : detectadas) {
            if (alertas.registrar(Alerta.nueva(billeteraId, actual.transaccionId(), d.regla(), d.detalle(), operacion.fecha()))) {
                nuevas++;
            }
        }
        return nuevas;
    }

    /**
     * RN-38: si lo retirado en la ventana (por defecto 24 horas) llega al porcentaje configurado de lo recargado en la
     * misma ventana, la billetera se usa como paso del dinero: alerta RECARGA_RETIRO_RAPIDO.
     */
    private int evaluarRetiro(TransaccionRegistrada operacion) {
        var billeteraId = operacion.billeteraOrigenId();
        if (billeteraId == null) return 0;
        var dia = operacion.fecha().atZoneSameInstant(clock.getZone()).toLocalDate();
        var horas = parametros.horasAlertaRetiro(dia);
        var porcentaje = parametros.porcentajeAlertaRetiro(dia);
        var desde = operacion.fecha().minus(Duration.ofHours(horas));
        var totales = billetera.recargasYRetiros(billeteraId, desde, operacion.fecha().plusSeconds(1));
        if (!totales.recargado().mayorQue(com.projects.kapikua_api.shared.Dinero.CERO)) return 0;
        var umbral = totales.recargado().multiplicar(porcentaje.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP));
        if (totales.retirado().menorQue(umbral)) return 0;
        var detalle = "En %d horas recargó %s y retiró %s (%s %% o más de lo recargado). Retiro N° %d."
                .formatted(horas, totales.recargado(), totales.retirado(), porcentaje.stripTrailingZeros().toPlainString(),
                        operacion.transaccionId());
        return alertas.registrar(Alerta.nueva(billeteraId, operacion.transaccionId(), ReglaAlerta.RECARGA_RETIRO_RAPIDO,
                detalle, operacion.fecha())) ? 1 : 0;
    }

    /** CU-19: cada diferencia de la conciliación queda como alerta; la misma referencia no se registra dos veces. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean registrarDiferencia(DiferenciaConciliacion diferencia) {
        if (diferencia.billeteraId() == null) return false;
        return alertas.registrar(Alerta.diferenciaConciliacion(diferencia.billeteraId(), diferencia.referencia(),
                diferencia.detalle(), diferencia.fecha()));
    }

    @Override
    public List<ResumenAlerta> pendientes() {
        return alertas.pendientes().stream().map(this::resumen).toList();
    }

    @Override
    public List<ResumenAlerta> revisadas(int limite) {
        return alertas.revisadas(limite).stream().map(this::resumen).toList();
    }

    @Override
    public Result<DetalleAlerta, ErrorCumplimiento> detalle(Long alertaId) {
        var alerta = alertas.porId(alertaId);
        if (alerta.isEmpty()) return Result.err(new ErrorCumplimiento.AlertaNoEncontrada());
        var a = alerta.get();
        var operaciones = billetera.operaciones(a.getBilleteraId(),
                a.getFecha().minus(ReglasOperacionesInusuales.VENTANA_FRACCIONAMIENTO), a.getFecha().plusSeconds(1));
        var revisor = a.getRevisadoPor() == null ? null
                : datos.cliente(a.getRevisadoPor()).map(DatosClientePort.DatosCliente::nombre).orElse("—");
        return Result.ok(new DetalleAlerta(resumen(a), a.getTransaccionId(), a.getReferencia(), operaciones, a.getComentario(), revisor,
                a.getFechaRevision(), billetera.billeteraBloqueada(a.getBilleteraId())));
    }

    /**
     * La transacción es programática (EjecutorTransaccional) a propósito: un conflicto de versión puede saltar al
     * hacer commit, y así se atrapa aquí y se devuelve como OperacionConcurrente. Con @Transactional saldría del método.
     */
    @Override
    public Result<Void, ErrorCumplimiento> revisar(Long alertaId, UsuarioId administrador, EstadoAlerta decision,
                                                   String comentario, boolean bloquear, String motivoBloqueo) {
        if (bloquear && decision != EstadoAlerta.ESCALADA) return Result.err(new ErrorCumplimiento.BloqueoSoloAlEscalar());
        var motivo = motivoBloqueo == null ? "" : motivoBloqueo.strip();
        if (bloquear && (motivo.length() < 5 || motivo.length() > 150)) {
            return Result.err(new ErrorCumplimiento.MotivoBloqueoInvalido());
        }
        try {
            return ejecutor.ejecutarResultado(() -> {
                var alerta = alertas.porId(alertaId);
                if (alerta.isEmpty()) return Result.err(new ErrorCumplimiento.AlertaNoEncontrada());
                var revision = alerta.get().revisar(decision, comentario, administrador, OffsetDateTime.now(clock));
                if (revision instanceof Result.Err<Void, ErrorCumplimiento> err) return err;
                if (!alertas.guardarRevision(alerta.get())) return Result.err(new ErrorCumplimiento.AlertaYaRevisada());
                if (bloquear) {
                    var fallo = billetera.bloquear(alerta.get().getBilleteraId(), motivo);
                    if (fallo.isPresent()) return Result.err(new ErrorCumplimiento.BloqueoFallido(fallo.get()));
                }
                return Result.ok();
            });
        } catch (OptimisticLockingFailureException e) {
            return Result.err(new ErrorCumplimiento.OperacionConcurrente());
        }
    }

    private ResumenAlerta resumen(Alerta a) {
        var cliente = billetera.titular(a.getBilleteraId()).flatMap(datos::cliente)
                .map(c -> new Cliente(c.nombre(), c.dniEnmascarado())).orElse(DESCONOCIDO);
        return new ResumenAlerta(a.getId(), a.getRegla(), cliente, a.getDetalle(), a.getFecha(), a.getEstado());
    }
}
