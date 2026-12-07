package com.projects.kapikua_api.evaluacion.application.port.in;

import com.projects.kapikua_api.evaluacion.domain.error.ErrorEvaluacion;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ConsultarEvaluacionUseCase {
    Optional<ResultadoEvaluacion> porId(Long evaluacionId);

    Result<NivelCliente, ErrorEvaluacion> nivel(UsuarioId usuarioId);

    /** Nivel de cada usuario que ya tiene historial (los que no lo tienen no aparecen). Lo usan los reportes. */
    Map<Long, Integer> niveles(Collection<UsuarioId> usuarios);

    record NivelCliente(int nivel, int nivelMaximo, BigDecimal porcentajeCapacidad, int cuotasMinimas, int maxCuotas,
                        BigDecimal tea, int creditosPagadosEnNivel, int creditosParaSubir, boolean ofreceAval,
                        boolean bloqueado, UsoMinimo usoMinimo, Siguiente siguiente, List<Escalon> escalones) {
        public NivelCliente {
            escalones = escalones == null ? List.of() : List.copyOf(escalones);
        }
    }

    /**
     * Condiciones de cada nivel y lo que hay que hacer para llegar a él. El aval es opcional y mejora la oferta
     * ({@code ofreceAval}); sin aval se aplica {@code porcentajeSinAval}. El nivel 0 tiene topes fijos
     * ({@code topeSinAval} y {@code topeConAval}); en los demás niveles son {@code null}.
     */
    record Escalon(int nivel, BigDecimal porcentajeCapacidad, BigDecimal porcentajeSinAval, int maxCuotas,
                   BigDecimal tea, boolean ofreceAval, Dinero topeSinAval, Dinero topeConAval,
                   int creditosParaLlegar) {
        public boolean esArranque() {
            return topeSinAval != null;
        }
    }

    record UsoMinimo(long dias, int diasRequeridos, int semanasConCobros, int semanasRequeridas,
                     int cobros, int cobrosRequeridos, Dinero promedioSemanal) {
        public boolean cumple() {
            return dias >= diasRequeridos && semanasConCobros >= semanasRequeridas && cobros >= cobrosRequeridos;
        }
    }

    record Siguiente(int nivel, BigDecimal porcentajeCapacidad, int maxCuotas, BigDecimal tea, boolean ofreceAval) {}
}
