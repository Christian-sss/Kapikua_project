package com.projects.kapikua_api.credito.client;

import com.projects.kapikua_api.billetera.application.port.in.ConsultarBilleteraUseCase;
import com.projects.kapikua_api.billetera.application.port.in.OperacionesCreditoUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.credito.client.ClientesCredito;
import com.projects.kapikua_api.credito.client.EvaluacionCrediticia;
import com.projects.kapikua_api.credito.client.OperacionesBilletera;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.evaluacion.application.port.in.ConsultarEvaluacionUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.ConsultarEvaluacionUseCase.NivelCliente;
import com.projects.kapikua_api.evaluacion.application.port.in.EvaluarSolicitudUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.ResultadoEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.model.Destino;
import com.projects.kapikua_api.evaluacion.domain.model.SolicitudCredito;
import com.projects.kapikua_api.identidad.dto.DatosIdentidad;
import com.projects.kapikua_api.identidad.service.IdentidadService;
import com.projects.kapikua_api.identidad.service.ConsentimientoService;
import com.projects.kapikua_api.identidad.entity.TipoConsentimiento;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
class EvaluacionCrediticiaAdapter implements EvaluacionCrediticia {
    private final EvaluarSolicitudUseCase evaluar;
    private final ConsultarEvaluacionUseCase consultar;

    EvaluacionCrediticiaAdapter(EvaluarSolicitudUseCase evaluar, ConsultarEvaluacionUseCase consultar) {
        this.evaluar = evaluar;
        this.consultar = consultar;
    }

    @Override
    public Result<ResultadoEvaluacion, ErrorCredito> evaluar(UsuarioId usuarioId, Dinero monto, int cuotas, Destino destino) {
        return evaluar.evaluar(usuarioId, new SolicitudCredito(monto, cuotas, destino))
                .mapErr(e -> new ErrorCredito.NoSePudoEvaluar(e.mensaje()));
    }

    @Override
    public Result<Void, ErrorCredito> evaluarAval(UsuarioId avalId) {
        return evaluar.evaluarAval(avalId).esOk() ? Result.ok() : Result.err(new ErrorCredito.AvalNoCalifica());
    }

    @Override
    public Optional<ResultadoEvaluacion> evaluacion(Long evaluacionId) {
        return consultar.porId(evaluacionId);
    }

    @Override
    public Result<NivelCliente, ErrorCredito> nivel(UsuarioId usuarioId) {
        return consultar.nivel(usuarioId).mapErr(e -> new ErrorCredito.NoSePudoEvaluar(e.mensaje()));
    }
}

@Component
class OperacionesBilleteraAdapter implements OperacionesBilletera {
    private final OperacionesCreditoUseCase operaciones;
    private final ConsultarBilleteraUseCase consultar;

    OperacionesBilleteraAdapter(OperacionesCreditoUseCase operaciones, ConsultarBilleteraUseCase consultar) {
        this.operaciones = operaciones;
        this.consultar = consultar;
    }

    @Override
    public Result<Void, ErrorCredito> verificarIngreso(UsuarioId usuarioId, Dinero monto) {
        return operaciones.verificarIngreso(usuarioId, monto)
                .mapErr(e -> new ErrorCredito.DesembolsoNoPermitido(e.mensaje()));
    }

    @Override
    public Result<Long, ErrorCredito> acreditarDesembolso(UsuarioId usuarioId, Dinero monto, String referencia,
                                                          String descripcion) {
        return operaciones.acreditarDesembolso(usuarioId, monto, referencia, descripcion)
                .mapErr(e -> new ErrorCredito.DesembolsoNoPermitido(e.mensaje()));
    }

    @Override
    public Optional<UsuarioId> usuarioPorCelular(String celular) {
        return consultar.usuarioPorCelular(celular);
    }

    @Override
    public Dinero apartar(UsuarioId usuarioId, Dinero monto) {
        return operaciones.apartar(usuarioId, monto) instanceof Result.Ok<Dinero, ErrorBilletera> ok ? ok.valor() : Dinero.CERO;
    }

    @Override
    public Result<Void, ErrorCredito> liberarApartado(UsuarioId usuarioId, Dinero monto) {
        return operaciones.liberarApartado(usuarioId, monto)
                .mapErr(e -> new ErrorCredito.OperacionBilleteraNoPermitida(e.mensaje()));
    }

    @Override
    public Result<Cargo, ErrorCredito> cobrar(UsuarioId usuarioId, Dinero monto, Dinero usarApartado, boolean exigirTodo,
                                              boolean anticipado, String referencia, String descripcion) {
        return operaciones.cobrar(usuarioId, monto, usarApartado, exigirTodo, anticipado, referencia, descripcion)
                .map(c -> new Cargo(c.transaccionId(), c.cobrado(), c.deApartado(), c.nuevo()))
                .mapErr(e -> e instanceof ErrorBilletera.SaldoInsuficiente
                        ? new ErrorCredito.SaldoInsuficienteParaPagar(monto.toString())
                        : new ErrorCredito.OperacionBilleteraNoPermitida(e.mensaje()));
    }

    @Override
    public Result<Cargo, ErrorCredito> reembolsarAval(UsuarioId deudor, UsuarioId aval, Dinero monto,
                                                      String referencia, String descripcion) {
        return operaciones.reembolsarAval(deudor, aval, monto, referencia, descripcion)
                .map(c -> new Cargo(c.transaccionId(), c.cobrado(), c.deApartado(), c.nuevo()))
                .mapErr(e -> e instanceof ErrorBilletera.SaldoInsuficiente
                        ? new ErrorCredito.SaldoInsuficienteParaPagar(monto.toString())
                        : new ErrorCredito.OperacionBilleteraNoPermitida(e.mensaje()));
    }
}

@Component
class ClientesCreditoAdapter implements ClientesCredito {
    private final ConsentimientoService consentimientos;
    private final IdentidadService identidad;

    ClientesCreditoAdapter(ConsentimientoService consentimientos, IdentidadService identidad) {
        this.consentimientos = consentimientos;
        this.identidad = identidad;
    }

    @Override
    public void otorgarConsentimientosDeSolicitud(UsuarioId usuarioId) {
        consentimientos.otorgar(usuarioId, TipoConsentimiento.EVALUACION_CON_BILLETERA);
        consentimientos.otorgar(usuarioId, TipoConsentimiento.ENVIO_DATOS_EFA);
    }

    @Override
    public void otorgarConsentimientoDeGarantia(UsuarioId avalId) {
        consentimientos.otorgar(avalId, TipoConsentimiento.GARANTIA_AVAL);
    }

    @Override
    public Optional<String> dni(UsuarioId usuarioId) {
        return identidad.porId(usuarioId).map(DatosIdentidad::dni);
    }

    @Override
    public String nombreEnmascarado(UsuarioId usuarioId) {
        return identidad.nombreEnmascarado(usuarioId);
    }
}
