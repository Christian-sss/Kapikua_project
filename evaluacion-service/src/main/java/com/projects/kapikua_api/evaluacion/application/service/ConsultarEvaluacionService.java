package com.projects.kapikua_api.evaluacion.application.service;

import com.projects.kapikua_api.evaluacion.application.port.in.ConsultarEvaluacionUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.ResultadoEvaluacion;
import com.projects.kapikua_api.evaluacion.application.port.out.CobrosCliente;
import com.projects.kapikua_api.evaluacion.application.port.out.EvaluacionRepositoryPort;
import com.projects.kapikua_api.evaluacion.application.port.out.HistorialRepositoryPort;
import com.projects.kapikua_api.evaluacion.application.port.out.ParametrosPolitica;
import com.projects.kapikua_api.evaluacion.domain.error.ErrorEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.model.HistorialCrediticio;
import com.projects.kapikua_api.evaluacion.domain.model.ParametrosCredito;
import com.projects.kapikua_api.evaluacion.domain.model.ReglasNivel;
import com.projects.kapikua_api.evaluacion.domain.service.PoliticaCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

@Service
public class ConsultarEvaluacionService implements ConsultarEvaluacionUseCase {

    private final EvaluacionRepositoryPort evaluaciones;
    private final HistorialRepositoryPort historiales;
    private final ParametrosPolitica parametros;
    private final CobrosCliente cobros;
    private final Clock clock;

    public ConsultarEvaluacionService(EvaluacionRepositoryPort evaluaciones, HistorialRepositoryPort historiales,
                                      ParametrosPolitica parametros, CobrosCliente cobros, Clock clock) {
        this.evaluaciones = evaluaciones;
        this.historiales = historiales;
        this.parametros = parametros;
        this.cobros = cobros;
        this.clock = clock;
    }

    @Override
    public Optional<ResultadoEvaluacion> porId(Long evaluacionId) {
        return evaluaciones.porId(evaluacionId).map(ResultadoEvaluacion::de);
    }

    @Override
    public Map<Long, Integer> niveles(Collection<UsuarioId> usuarios) {
        return usuarios.isEmpty() ? Map.of() : historiales.nivelesDe(usuarios);
    }

    @Override
    public Result<NivelCliente, ErrorEvaluacion> nivel(UsuarioId usuarioId) {
        var hoy = LocalDate.now(clock);
        return parametros.vigentes(hoy).flatMap(politica -> nivelSegun(politica, usuarioId, hoy));
    }

    private Result<NivelCliente, ErrorEvaluacion> nivelSegun(ParametrosCredito politica, UsuarioId usuarioId,
                                                             LocalDate hoy) {
        var limites = politica.limitesCredito();
        var reglasNivel = politica.reglasNivel();

        var h = historiales.porUsuario(usuarioId).orElseGet(() -> HistorialCrediticio.nuevo(usuarioId));
        var periodo = cobros.delPeriodo(usuarioId, hoy, politica.usoMinimo().periodoCobrosSemanas());
        if (periodo.isEmpty()) return Result.err(new ErrorEvaluacion.UsuarioNoEncontrado());
        var c = periodo.get();
        // RN-08: se muestra el nivel en que se evaluaría; el cambio se guarda recién al evaluar una solicitud.
        PoliticaCredito.ubicarNivelDeArranque(h, c, politica);
        var usoMinimo = politica.usoMinimoPara(h.getNivel());
        var actual = reglasNivel.nivel(h.getNivel());

        var uso = new UsoMinimo(c.diasAntiguedad(), usoMinimo.usoMinDias(), c.semanasConCobros(),
                usoMinimo.usoMinSemanasConCobro(), c.cantidadCobros(), usoMinimo.usoMinCobros(),
                Dinero.de(c.promedioSemanal()));
        Siguiente siguiente = null;
        var nivelMaximo = reglasNivel.nivelMaximo();
        if (h.getNivel() < nivelMaximo) {
            var s = reglasNivel.nivel(h.getNivel() + 1);
            siguiente = new Siguiente(s.nivel(), s.porcentajeCapacidad(), s.maxCuotas(),
                    s.tea().min(limites.tasaMaxima()), reglasNivel.ofreceAval(s.nivel()));
        }
        var escalones = new ArrayList<Escalon>();
        var nivelMinimo = reglasNivel.nivelMinimo();
        for (int k = nivelMinimo; k <= nivelMaximo; k++) {
            escalones.add(escalon(reglasNivel, k, nivelMinimo, limites.tasaMaxima()));
        }
        return Result.ok(new NivelCliente(h.getNivel(), nivelMaximo, actual.porcentajeCapacidad(),
                limites.cuotasMinimas(), actual.maxCuotas(), actual.tea().min(limites.tasaMaxima()),
                h.getCreditosPagadosEnNivel(), actual.creditosParaSubir(), reglasNivel.ofreceAval(h.getNivel()),
                h.isBloqueadoInterno(), uso, siguiente, escalones));
    }

    private static Escalon escalon(ReglasNivel reglasNivel, int k, int nivelMinimo, BigDecimal tasaMaxima) {
        var cn = reglasNivel.nivel(k);
        int paraLlegar = k == nivelMinimo ? 0 : reglasNivel.nivel(k - 1).creditosParaSubir();
        var ofreceAval = reglasNivel.ofreceAval(k);
        var arranque = reglasNivel.esArranque(k);
        var porcentajeSinAval = ofreceAval && !arranque
                ? cn.porcentajeCapacidad().multiply(reglasNivel.porcentajeSinAval())
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_EVEN)
                : cn.porcentajeCapacidad();
        var topes = arranque ? reglasNivel.topesArranque() : null;
        return new Escalon(k, cn.porcentajeCapacidad(), porcentajeSinAval, cn.maxCuotas(), cn.tea().min(tasaMaxima),
                ofreceAval, topes == null ? null : topes.sinAval(), topes == null ? null : topes.conAval(), paraLlegar);
    }
}
