package com.projects.kapikua_api.evaluacion.domain.service;

import com.projects.kapikua_api.evaluacion.domain.error.ErrorEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.model.AvalCalificado;
import com.projects.kapikua_api.evaluacion.domain.model.ClasificacionSbs;
import com.projects.kapikua_api.evaluacion.domain.model.CobrosDelPeriodo;
import com.projects.kapikua_api.evaluacion.domain.model.CondicionesNivel;
import com.projects.kapikua_api.evaluacion.domain.model.CondicionesSugeridas;
import com.projects.kapikua_api.evaluacion.domain.model.ConfiguracionFactoresScore;
import com.projects.kapikua_api.evaluacion.domain.model.ContextoEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.model.ContextoEvaluacion.OfertaViable;
import com.projects.kapikua_api.evaluacion.domain.model.Evaluacion;
import com.projects.kapikua_api.evaluacion.domain.model.FactorEvaluado;
import com.projects.kapikua_api.evaluacion.domain.model.HistorialCrediticio;
import com.projects.kapikua_api.evaluacion.domain.model.InformeCentral;
import com.projects.kapikua_api.evaluacion.domain.model.LimitesCredito;
import com.projects.kapikua_api.evaluacion.domain.model.ParametrosCredito;
import com.projects.kapikua_api.evaluacion.domain.model.ReglasScore.ReglasRecomendacion;
import com.projects.kapikua_api.evaluacion.domain.model.SolicitudCredito;
import com.projects.kapikua_api.evaluacion.domain.service.score.DatosScore;
import com.projects.kapikua_api.evaluacion.domain.service.score.FactoresScore;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.MatematicaFinanciera;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public final class PoliticaCredito {

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    private static final List<EstrategiaRecomendacion> ESTRATEGIAS = List.of(
            new RecomendacionNoApto(),
            new RecomendacionApto(),
            new RecomendacionAptoConAjuste());

    private PoliticaCredito() {
    }

    /**
     * Solicitud que ya pasó la verificación de elegibilidad. Solo {@link #verificarElegibilidad} puede crearla,
     * así que {@link #evaluar} nunca recibe una solicitud sin verificar.
     */
    public static final class SolicitudElegible {
        private final SolicitudCredito solicitud;
        private final CobrosDelPeriodo cobros;
        private final HistorialCrediticio historial;
        private final ParametrosCredito parametros;
        private final CondicionesNivel nivel;

        private SolicitudElegible(
                SolicitudCredito solicitud,
                CobrosDelPeriodo cobros,
                HistorialCrediticio historial,
                ParametrosCredito parametros,
                CondicionesNivel nivel
        ) {
            this.solicitud = solicitud;
            this.cobros = cobros;
            this.historial = historial;
            this.parametros = parametros;
            this.nivel = nivel;
        }
    }

    public static Result<SolicitudElegible, ErrorEvaluacion> verificarElegibilidad(
            SolicitudCredito solicitud,
            CobrosDelPeriodo cobros,
            HistorialCrediticio historial,
            ParametrosCredito p
    ) {
        var nivel = p.reglasNivel().nivel(historial.getNivel());

        if (solicitud.monto().esCero())
            return Result.err(new ErrorEvaluacion.MontoInvalido());

        var falta = p.usoMinimoPara(historial.getNivel()).faltante(cobros);

        if (falta.isPresent())
            return Result.err(new ErrorEvaluacion.BilleteraSinUsoMinimo(falta.get()));

        var cuotasMinimas = p.limitesCredito().cuotasMinimas();

        if (solicitud.cuotas() < cuotasMinimas || solicitud.cuotas() > nivel.maxCuotas()) {
            return Result.err(new ErrorEvaluacion.CuotasFueraDeRango(cuotasMinimas, nivel.maxCuotas()));
        }

        return Result.ok(new SolicitudElegible(solicitud, cobros, historial, p, nivel));
    }

    public static Result<Evaluacion, ErrorEvaluacion> evaluar(
            UsuarioId usuarioId,
            SolicitudElegible elegible,
            InformeCentral central,
            OffsetDateTime ahora
    ) {
        var solicitud = elegible.solicitud;
        var cobros = elegible.cobros;
        var historial = elegible.historial;
        var p = elegible.parametros;
        var nivel = elegible.nivel;

        var limites = p.limitesCredito();
        var reglas = p.score().recomendacion();

        var eliminatoria = reglaEliminatoria(solicitud, central, historial, limites.deudaMaxima());

        if (eliminatoria.isPresent()) {
            return Result.ok(recomendar(contextoEliminado(usuarioId, solicitud, central, reglas, ahora, eliminatoria)));
        }

        var capacidad = CapacidadPago.de(nivel, limites, cobros);

        var detalleScore = calcularScore(solicitud, cobros, central, historial, capacidad, p.score().factores());

        var puntaje = detalleScore.puntaje();
        var montoSinAval = ajustarPorRiesgo(montoPosible(solicitud, nivel, porcentajeSinAval(p, nivel), tope(p, nivel, false),
                capacidad), solicitud, puntaje, central, reglas);
        var montoConAval = montoConAval(solicitud, nivel, p, capacidad, puntaje, central, reglas)
                .filter(m -> m.mayorQue(montoSinAval));

        var oferta = armarOferta(montoSinAval, montoConAval, solicitud, capacidad, p);
        var contexto = new ContextoEvaluacion(usuarioId, solicitud, central, detalleScore,
                reglas, ahora, Optional.of(oferta), Optional.empty());
        return Result.ok(recomendar(contexto));
    }

    private static ContextoEvaluacion contextoEliminado(
            UsuarioId usuarioId,
            SolicitudCredito solicitud,
            InformeCentral central,
            ReglasRecomendacion reglas,
            OffsetDateTime ahora,
            Optional<String> motivo
    ) {
        return new ContextoEvaluacion(usuarioId, solicitud, central, new Evaluacion.DetalleScore(null, List.of()),
                reglas, ahora, Optional.empty(), motivo);
    }

    /**
     * Cifras de capacidad de pago que se calculan una vez y usan el score, el monto posible y la oferta.
     */
    private record CapacidadPago(BigDecimal tea, BigDecimal tasaSemanal, BigDecimal promedioSemanal,
                                 BigDecimal cuotaMaxima) {
        static CapacidadPago de(CondicionesNivel nivel, LimitesCredito limites, CobrosDelPeriodo cobros) {
            var tea = nivel.tea().min(limites.tasaMaxima());
            var promedio = cobros.promedioSemanal();
            return new CapacidadPago(tea, MatematicaFinanciera.tasaSemanal(tea), promedio,
                    aplicarPorcentaje(promedio, limites.porcentajeCapacidadPago()));
        }
    }

    private static Evaluacion.DetalleScore calcularScore(
            SolicitudCredito solicitud,
            CobrosDelPeriodo cobros,
            InformeCentral central,
            HistorialCrediticio historial,
            CapacidadPago capacidad,
            ConfiguracionFactoresScore configuracion
    ) {
        var cuotaPedida = MatematicaFinanciera.cuota(solicitud.monto(), capacidad.tasaSemanal(), solicitud.cuotas());

        var datos = new DatosScore(cobros, central, historial, cuotaPedida, capacidad.cuotaMaxima());
        var factores = FactoresScore.evaluar(datos, configuracion);

        var score = factores.stream()
                .map(FactorEvaluado::aporte)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(0, RoundingMode.HALF_UP)
                .intValueExact();

        return new Evaluacion.DetalleScore(score, factores);
    }


    /**
     * Monto con aval (RN-13, RN-21): solo en los niveles que lo permiten (0 a 2), con el porcentaje completo del
     * nivel y, en el nivel 0, con el tope fijo con aval.
     */
    private static Optional<Dinero> montoConAval(
            SolicitudCredito solicitud,
            CondicionesNivel nivel,
            ParametrosCredito p,
            CapacidadPago capacidad,
            int puntaje,
            InformeCentral central,
            ReglasRecomendacion reglas
    ) {
        if (!p.reglasNivel().ofreceAval(nivel.nivel())) return Optional.empty();
        var posible = montoPosible(solicitud, nivel, nivel.porcentajeCapacidad(), tope(p, nivel, true), capacidad);
        return Optional.of(ajustarPorRiesgo(posible, solicitud, puntaje, central, reglas));
    }

    /** En los niveles 1 y 2, sin aval se aplica solo una parte del porcentaje del nivel (RN-13, RN-14). */
    private static BigDecimal porcentajeSinAval(ParametrosCredito p, CondicionesNivel nivel) {
        var reglasNivel = p.reglasNivel();
        if (reglasNivel.esArranque(nivel.nivel()) || !reglasNivel.ofreceAval(nivel.nivel())) {
            return nivel.porcentajeCapacidad();
        }
        return aplicarPorcentaje(nivel.porcentajeCapacidad(), reglasNivel.porcentajeSinAval());
    }

    /** Tope por operación; en el nivel 0, además, el tope fijo sin aval o con aval (RN-14). */
    private static Dinero tope(ParametrosCredito p, CondicionesNivel nivel, boolean conAval) {
        var topePorOperacion = p.limitesCredito().topePorOperacion();
        var reglasNivel = p.reglasNivel();
        if (!reglasNivel.esArranque(nivel.nivel())) return topePorOperacion;
        var topeArranque = reglasNivel.topesArranque().tope(conAval);
        return topeArranque.menorQue(topePorOperacion) ? topeArranque : topePorOperacion;
    }

    private static BigDecimal montoPosible(
            SolicitudCredito solicitud,
            CondicionesNivel nivel,
            BigDecimal porcentajeNivel,
            Dinero tope,
            CapacidadPago capacidad
    ) {
        var cuotaMaxima = capacidad.cuotaMaxima();
        var tasaSemanal = capacidad.tasaSemanal();
        var capacidadNivel = aplicarPorcentaje(
                MatematicaFinanciera.valorPresente(cuotaMaxima, tasaSemanal, nivel.maxCuotas()), porcentajeNivel);
        var capacidadConSusCuotas = MatematicaFinanciera.valorPresente(cuotaMaxima, tasaSemanal, solicitud.cuotas());
        return Stream.of(solicitud.monto().valor(), capacidadNivel, capacidadConSusCuotas, tope.valor())
                .min(BigDecimal::compareTo).orElseThrow()
                .setScale(2, RoundingMode.DOWN);
    }

    private static Dinero ajustarPorRiesgo(
            BigDecimal montoPosible,
            SolicitudCredito solicitud,
            int score,
            InformeCentral central,
            ReglasRecomendacion reglas
    ) {
        if (score >= reglas.scoreAjuste()
                && ContextoEvaluacion.requiereAjustePorRiesgo(score, central.clasificacion(), reglas)) {
            var montoAjustado = solicitud.monto().valor().multiply(reglas.porcentajeAjuste())
                    .divide(CIEN, 2, RoundingMode.DOWN);
            return Dinero.de(montoPosible.min(montoAjustado));
        }
        return Dinero.de(montoPosible);
    }


    private static OfertaViable armarOferta(
            Dinero monto,
            Optional<Dinero> montoConAval,
            SolicitudCredito solicitud,
            CapacidadPago capacidad,
            ParametrosCredito p
    ) {
        var cuota = MatematicaFinanciera.cuota(monto, capacidad.tasaSemanal(), solicitud.cuotas());

        var condiciones = new CondicionesSugeridas(monto, solicitud.cuotas(), capacidad.tea(), cuota,
                p.retencion().porcentaje(cuota, capacidad.promedioSemanal()));
        return new OfertaViable(condiciones, p.limitesCredito().cuotaMinima(), montoConAval);
    }

    private static BigDecimal aplicarPorcentaje(BigDecimal base, BigDecimal porcentaje) {
        return base.multiply(porcentaje).divide(CIEN, 10, RoundingMode.HALF_EVEN);
    }

    private static Evaluacion recomendar(ContextoEvaluacion contexto) {
        return ESTRATEGIAS.stream()
                .filter(estrategia -> estrategia.aplica(contexto))
                .findFirst().orElseThrow().evaluar(contexto);
    }

    public static Result<AvalCalificado, ErrorEvaluacion> evaluarAval(
            boolean identidadValidada,
            InformeCentral central,
            HistorialCrediticio historial
    ) {
        if (!identidadValidada)
            return Result.err(new ErrorEvaluacion.AvalIdentidadNoValidada());

        return validarAval(central, historial);
    }

    private static Result<AvalCalificado, ErrorEvaluacion> validarAval(
            InformeCentral informeCentral,
            HistorialCrediticio historial
    ) {

        if (informeCentral.clasificacion() != ClasificacionSbs.NORMAL)
            return Result.err(new ErrorEvaluacion.AvalClasificacionNoNormal());

        if (historial.isBloqueadoInterno())
            return Result.err(new ErrorEvaluacion.AvalBloqueado());

        return Result.ok(new AvalCalificado(historial.getUsuarioId(), informeCentral.clasificacion(),
                historial.getMaxDiasAtraso()));
    }



    /**
     * RN-08: un cliente sin créditos previos que ya cumple el uso mínimo del nivel 1 se evalúa en el nivel 1.
     * Devuelve {@code true} si el historial cambió y hay que guardarlo.
     */
    public static boolean ubicarNivelDeArranque(HistorialCrediticio historial, CobrosDelPeriodo cobros,
                                                ParametrosCredito p) {
        return historial.getNivel() == 0 && p.usoMinimo().cumple(cobros) && historial.saltarArranque();
    }

    private static Optional<String> reglaEliminatoria(SolicitudCredito s, InformeCentral central, HistorialCrediticio h,
                                                      Dinero deudaMaxima) {
        if (h.isBloqueadoInterno()) return Optional.of("Tienes un bloqueo interno por atrasos en créditos anteriores.");
        if (central.clasificacion() != null && central.clasificacion().esEliminatoria()) {
            return Optional.of("Tu clasificación en el sistema financiero es " + central.clasificacion() + ".");
        }
        if (central.deudaTotal().sumar(s.monto()).mayorQue(deudaMaxima)) {
            return Optional.of("Tu deuda total en el sistema financiero más este crédito superaría " + deudaMaxima + ".");
        }
        return Optional.empty();
    }
}
