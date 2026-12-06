package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.ClientesCredito;
import com.projects.kapikua_api.credito.client.EvaluacionCrediticia;
import com.projects.kapikua_api.credito.repository.OfertaRepository;
import com.projects.kapikua_api.credito.client.OperacionesBilletera;
import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.dto.InvitacionAval;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso;
import org.springframework.stereotype.Service;

import java.time.Clock;

@Service
public class AvalService {
    private final SoporteOfertas soporte;
    private final DecisionEntidad decision;
    private final OfertaRepository ofertas;
    private final PrestamoRepository prestamos;
    private final EvaluacionCrediticia evaluacion;
    private final OperacionesBilletera billetera;
    private final ClientesCredito clientes;
    private final CodigoUnSoloUso codigos;
    private final EjecutorTransaccional ejecutor;
    private final Clock clock;

    AvalService(SoporteOfertas soporte, DecisionEntidad decision, OfertaRepository ofertas,
                PrestamoRepository prestamos, EvaluacionCrediticia evaluacion, OperacionesBilletera billetera,
                ClientesCredito clientes, CodigoUnSoloUso codigos, EjecutorTransaccional ejecutor, Clock clock) {
        this.soporte = soporte;
        this.decision = decision;
        this.ofertas = ofertas;
        this.prestamos = prestamos;
        this.evaluacion = evaluacion;
        this.billetera = billetera;
        this.clientes = clientes;
        this.codigos = codigos;
        this.ejecutor = ejecutor;
        this.clock = clock;
    }

    public Result<Void, ErrorCredito> designar(UsuarioId deudor, Long ofertaId, String celularAval) {
        return soporte.actualizada(ofertaId, deudor).flatMap(oferta -> oferta.getUsuarioId().equals(deudor)
                ? soporte.evaluacionDe(oferta).flatMap(ev -> ev.ofreceAval()
                        ? designarAval(deudor, ofertaId, celularAval)
                        : Result.err(new ErrorCredito.AvalNoRequerido()))
                : Result.err(new ErrorCredito.OfertaNoEncontrada()));
    }

    /** El cliente continúa con la oferta sin aval (RN-21) y la solicitud va a la entidad aliada. */
    public Result<Void, ErrorCredito> continuarSinAval(UsuarioId deudor, Long ofertaId) {
        var elegida = soporte.actualizada(ofertaId, deudor).flatMap(oferta -> oferta.getUsuarioId().equals(deudor)
                ? ejecutor.ejecutarResultado(() -> {
                    var o = ofertas.porId(ofertaId).orElseThrow();
                    var r = o.elegirSinAval();
                    if (r.esOk()) ofertas.guardar(o);
                    return r;
                })
                : Result.err(new ErrorCredito.OfertaNoEncontrada()));
        return elegida.flatMap(ok -> decision.pedirSiEstaLista(ofertaId));
    }

    private Result<Void, ErrorCredito> designarAval(UsuarioId deudor, Long ofertaId, String celularAval) {
        var aval = billetera.usuarioPorCelular(celularAval);
        if (aval.isEmpty()) return Result.err(new ErrorCredito.AvalNoEncontrado());
        var avalId = aval.get();
        if (avalId.equals(deudor)) return Result.err(new ErrorCredito.AvalMismoDeudor());
        if (ofertas.esAvalEnCursoDe(deudor, avalId)) return Result.err(new ErrorCredito.AvalCruzado());
        if (!evaluacion.evaluarAval(avalId).esOk()
                || ofertas.tieneGarantiaActiva(avalId)
                || prestamos.tienePrestamoEnMora(avalId)) {
            return Result.err(new ErrorCredito.AvalNoCalifica());
        }

        return soporte.reglas().flatMap(reglas -> ejecutor.ejecutarResultado(() -> {
            var o = ofertas.porId(ofertaId).orElseThrow();
            var designado = o.designarAval(avalId, reglas.maxAvales(), soporte.ahora());
            if (designado.esOk()) ofertas.guardar(o);
            return designado.<Void>map(a -> null);
        }));
    }

    public Result<InvitacionAval, ErrorCredito> invitacion(UsuarioId aval, Long ofertaId) {
        return soporte.actualizada(ofertaId, aval).flatMap(oferta -> {
            var invitacion = oferta.invitacionPendientePara(aval);
            if (invitacion.isEmpty()) return Result.err(new ErrorCredito.InvitacionNoEncontrada());
            return soporte.evaluacionDe(oferta).flatMap(ev -> soporte.reglas().map(reglas -> {
                var c = ev.condicionesElegidas(true);
                var plazo = reglas.plazoRespuestaAval();
                var codigo = codigos.generar(aval, CodigoUnSoloUso.Proposito.ACEPTAR_AVAL, detalle(ofertaId));
                return new InvitacionAval(ofertaId, clientes.nombreEnmascarado(oferta.getUsuarioId()), c.monto(),
                        c.cuotas(), c.cuota(), c.tea(), reglas.retencionMaxAval(),
                        invitacion.get().venceEn(plazo, oferta.finVigencia(clock.getZone())), codigo);
            }));
        });
    }

    public Result<Void, ErrorCredito> responder(UsuarioId aval, Long ofertaId, boolean acepta, String codigo,
                                                String dispositivo) {
        return soporte.actualizada(ofertaId, aval)
                .flatMap(oferta -> oferta.invitacionPendientePara(aval).isPresent()
                        ? soporte.reglas()
                        : Result.err(new ErrorCredito.InvitacionNoEncontrada()))
                .flatMap(reglas -> registrarRespuesta(aval, ofertaId, acepta, codigo, dispositivo,
                        reglas.retencionMaxAval()));
    }

    private Result<Void, ErrorCredito> registrarRespuesta(UsuarioId aval, Long ofertaId, boolean acepta, String codigo,
                                                          String dispositivo, int porcentaje) {
        if (acepta) {
            var valido = codigos.validar(aval, CodigoUnSoloUso.Proposito.ACEPTAR_AVAL, detalle(ofertaId), codigo);
            if (valido instanceof Result.Err<Void, CodigoUnSoloUso.CodigoError> err) {
                return Result.err(new ErrorCredito.CodigoNoValido(err.error().mensaje()));
            }
            if (ofertas.tieneGarantiaActiva(aval)) return Result.err(new ErrorCredito.AvalNoCalifica());
            clientes.otorgarConsentimientoDeGarantia(aval);
        }
        var respuesta = ejecutor.ejecutarResultado(() -> {
            var o = ofertas.porId(ofertaId).orElseThrow();
            var r = o.responderAval(aval, acepta, porcentaje, dispositivo, soporte.ahora());
            if (r.esOk()) ofertas.guardar(o);
            return r;
        });
        if (acepta && respuesta.esOk()) decision.pedirSiEstaLista(ofertaId);
        return respuesta.map(cambio -> null);
    }

    private static String detalle(Long ofertaId) {
        return "oferta|" + ofertaId;
    }
}
