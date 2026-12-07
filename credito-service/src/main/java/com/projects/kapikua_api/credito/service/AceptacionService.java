package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.ClientesCredito;
import com.projects.kapikua_api.credito.client.EntidadFinanciera;
import com.projects.kapikua_api.credito.repository.OfertaRepository;
import com.projects.kapikua_api.credito.client.OperacionesBilletera;
import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.credito.model.ReglasCredito;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.dto.HojaResumen;
import com.projects.kapikua_api.credito.model.CambioEstado;
import com.projects.kapikua_api.credito.model.ConstanciaAceptacion;
import com.projects.kapikua_api.credito.model.Oferta;
import com.projects.kapikua_api.credito.model.Prestamo;
import com.projects.kapikua_api.credito.model.CalculadoraFrancesa;
import com.projects.kapikua_api.credito.dto.ResultadoEvaluacion;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;

@Service
public class AceptacionService {
    private static final Logger log = LoggerFactory.getLogger(AceptacionService.class);

    private final SoporteOfertas soporte;
    private final DecisionEntidad decision;
    private final OfertaRepository ofertas;
    private final PrestamoRepository prestamos;
    private final EntidadFinanciera entidad;
    private final OperacionesBilletera billetera;
    private final ClientesCredito clientes;
    private final CodigoUnSoloUso codigos;
    private final SagaDesembolso saga;
    private final EjecutorTransaccional ejecutor;
    private final Clock clock;
    private final String versionHojaResumen;

    AceptacionService(SoporteOfertas soporte, DecisionEntidad decision, OfertaRepository ofertas,
                      PrestamoRepository prestamos, EntidadFinanciera entidad, OperacionesBilletera billetera,
                      ClientesCredito clientes, CodigoUnSoloUso codigos, SagaDesembolso saga,
                      EjecutorTransaccional ejecutor, Clock clock,
                      @Value("${kapikua.credito.version-hoja-resumen:HR-1.0}") String versionHojaResumen) {
        this.soporte = soporte;
        this.decision = decision;
        this.ofertas = ofertas;
        this.prestamos = prestamos;
        this.entidad = entidad;
        this.billetera = billetera;
        this.clientes = clientes;
        this.codigos = codigos;
        this.saga = saga;
        this.ejecutor = ejecutor;
        this.clock = clock;
        this.versionHojaResumen = versionHojaResumen;
    }

    public Result<Void, ErrorCredito> enviarAEntidad(
            UsuarioId usuarioId,
            Long ofertaId
    ) {
        return soporte.actualizada(ofertaId, usuarioId).flatMap(oferta -> oferta.getUsuarioId().equals(usuarioId)
                ? decision.pedirSiEstaLista(ofertaId)
                : Result.err(new ErrorCredito.OfertaNoEncontrada()));
    }

    public Result<HojaResumen, ErrorCredito> hojaResumen(UsuarioId usuarioId, Long ofertaId) {
        return aceptable(usuarioId, ofertaId).map(p -> {
            var c = p.oferta().getCondiciones();
            var cronograma = CalculadoraFrancesa.cronograma(c.monto(), c.tea(), c.cuotas(), LocalDate.now(clock));
            var codigo = codigos.generar(usuarioId, CodigoUnSoloUso.Proposito.ACEPTAR_OFERTA, detalle(ofertaId));
            var aval = p.oferta().avalAceptado().map(a -> clientes.nombreEnmascarado(a.getUsuarioAvalId())).orElse(null);
            return new HojaResumen(ofertaId, versionHojaResumen, c, cronograma.interesTotal(),
                    cronograma.totalAPagar(), p.reglas().tasaMoratoriaMaxima(), p.evaluacion().condiciones().porcentajeRetencion(),
                    aval, p.oferta().getVigenteHasta(), cronograma.cuotas(), codigo);
        });
    }

    /**
     * CU-10 con la saga del desembolso: valida, confirma con la entidad aliada, registra la aceptación y el préstamo
     * PENDIENTE_DESEMBOLSO, y pide el abono a billetera. Devuelve el préstamo VIGENTE o, si billetera no respondió, el
     * que sigue pendiente (la tarea de reintento lo completa). Si billetera lo rechazó, el préstamo queda ANULADO.
     */
    public Result<Long, ErrorCredito> aceptar(UsuarioId usuarioId, Long ofertaId, String codigo, String dispositivo,
                                              boolean autorizaCargo) {
        if (!autorizaCargo) return Result.err(new ErrorCredito.CargoNoAutorizado());
        return aceptable(usuarioId, ofertaId)
                .flatMap(p -> verificarAntesDeDesembolsar(usuarioId, ofertaId, codigo, p).map(ok -> p))
                .flatMap(p -> entidad.confirmarDesembolso(p.oferta().getCodigoSolicitudEfa())
                        .flatMap(codigoCredito -> registrarPendiente(ofertaId, dispositivo, p, codigoCredito)))
                .flatMap(this::desembolsar);
    }

    private Result<Void, ErrorCredito> verificarAntesDeDesembolsar(UsuarioId usuarioId, Long ofertaId, String codigo,
                                                                   Preparada p) {
        if (prestamos.tieneEnCurso(usuarioId)) return Result.err(new ErrorCredito.PrestamoActivoExistente());
        return codigos.validar(usuarioId, CodigoUnSoloUso.Proposito.ACEPTAR_OFERTA, detalle(ofertaId), codigo)
                .<ErrorCredito>mapErr(e -> new ErrorCredito.CodigoNoValido(e.mensaje()))
                .flatMap(ok -> verificarIngreso(usuarioId, p.oferta().getCondiciones().monto()));
    }

    /**
     * Si billetera no responde, la aceptación sigue: la saga pide el abono cuando vuelva y, si entonces billetera lo
     * rechaza (bloqueada o saldo máximo), anula el préstamo y avisa a la entidad aliada (paso 5).
     */
    private Result<Void, ErrorCredito> verificarIngreso(UsuarioId usuarioId, Dinero monto) {
        var verificacion = billetera.verificarIngreso(usuarioId, monto);
        if (verificacion instanceof Result.Err<Void, ErrorCredito>(ErrorCredito.BilleteraNoDisponible caida)) {
            log.warn("Billetera no respondió al verificar el ingreso del usuario {}: el desembolso queda a cargo de la saga",
                    usuarioId.valor());
            return Result.ok();
        }
        return verificacion;
    }

    /**
     * Saga, paso 1 (transacción local 1): la oferta queda ACEPTADA con su constancia y el préstamo, PENDIENTE_DESEMBOLSO
     * con la referencia {@code DES-{codigoCredito}}. Si no se puede registrar, la entidad aliada ya confirmó el
     * crédito: se le avisa la anulación (compensación).
     */
    private Result<Long, ErrorCredito> registrarPendiente(Long ofertaId, String dispositivo, Preparada p,
                                                          String codigoCredito) {
        var porcentaje = p.evaluacion().condiciones().porcentajeRetencion();
        Result<Long, ErrorCredito> resultado;
        try {
            resultado = ejecutor.ejecutarResultado(() -> {
                var o = ofertas.porId(ofertaId).orElseThrow();
                var ahora = soporte.ahora();
                var aceptada = o.aceptar(ahora, clock.getZone());
                if (aceptada instanceof Result.Err<CambioEstado, ErrorCredito> err) {
                    return Result.<Long, ErrorCredito>err(err.error());
                }
                var guardada = ofertas.guardar(o);
                var pendiente = Prestamo.pendienteDeDesembolso(guardada, codigoCredito, porcentaje,
                        new ConstanciaAceptacion(ahora, dispositivo, versionHojaResumen));
                return Result.<Long, ErrorCredito>ok(prestamos.registrar(pendiente).getId());
            });
        } catch (RuntimeException e) {
            anularEnEntidad(codigoCredito, "no se pudo registrar la aceptación");
            throw e;
        }
        if (resultado instanceof Result.Err<Long, ErrorCredito> err) {
            anularEnEntidad(codigoCredito, err.error().mensaje());
        }
        return resultado;
    }

    /** Saga, pasos 2 a 5: el abono en billetera. Solo el rechazo de billetera es un error para el cliente. */
    private Result<Long, ErrorCredito> desembolsar(Long prestamoId) {
        var avance = saga.avanzar(prestamoId);
        return avance.estado() == SagaDesembolso.Estado.ANULADO
                ? Result.err(new ErrorCredito.DesembolsoAnulado(avance.motivo()))
                : Result.ok(prestamoId);
    }

    private void anularEnEntidad(String codigoCredito, String motivo) {
        if (entidad.anularDesembolso(codigoCredito, motivo) instanceof Result.Err<Void, ErrorCredito> err) {
            log.error("Conciliar: la entidad aliada confirmó el crédito {} pero no se registró ni se pudo anular ({})",
                    codigoCredito, err.error().mensaje());
        }
    }

    private record Preparada(
            Oferta oferta,
            ResultadoEvaluacion evaluacion,
            ReglasCredito reglas
    ) {
    }

    private Result<Preparada, ErrorCredito> aceptable(UsuarioId usuarioId, Long ofertaId) {

        return soporte.actualizada(ofertaId, usuarioId).flatMap(oferta -> {
            if (!oferta.getUsuarioId().equals(usuarioId)) return Result.err(new ErrorCredito.OfertaNoEncontrada());
            return soporte.evaluacionDe(oferta).flatMap(evaluacion -> soporte.reglas().flatMap(reglas ->
                    oferta.verificarAceptable(soporte.ahora(), clock.getZone())
                            .map(ok -> new Preparada(oferta, evaluacion, reglas))));
        });
    }

    private static String detalle(Long ofertaId) {
        return "oferta|" + ofertaId;
    }
}
