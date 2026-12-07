package com.projects.kapikua_api.credito.dto;

import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;
import java.util.List;

/** Nivel del cliente y su escalera de condiciones, como lo entrega evaluación en {@code /internal/clientes/{id}/nivel}. */
public record NivelCliente(int nivel, int nivelMaximo, BigDecimal porcentajeCapacidad, int cuotasMinimas, int maxCuotas,
                           BigDecimal tea, int creditosPagadosEnNivel, int creditosParaSubir, boolean ofreceAval,
                           boolean bloqueado, UsoMinimo usoMinimo, Siguiente siguiente, List<Escalon> escalones) {
    public NivelCliente {
        escalones = escalones == null ? List.of() : List.copyOf(escalones);
    }

    /**
     * Condiciones de cada nivel y lo que hay que hacer para llegar a él. El aval es opcional y mejora la oferta
     * ({@code ofreceAval}); sin aval se aplica {@code porcentajeSinAval}. El nivel 0 tiene topes fijos
     * ({@code topeSinAval} y {@code topeConAval}); en los demás niveles son {@code null}.
     */
    public record Escalon(int nivel, BigDecimal porcentajeCapacidad, BigDecimal porcentajeSinAval, int maxCuotas,
                          BigDecimal tea, boolean ofreceAval, Dinero topeSinAval, Dinero topeConAval,
                          int creditosParaLlegar) {
        public boolean esArranque() {
            return topeSinAval != null;
        }
    }

    public record UsoMinimo(long dias, int diasRequeridos, int semanasConCobros, int semanasRequeridas,
                            int cobros, int cobrosRequeridos, Dinero promedioSemanal) {
        public boolean cumple() {
            return dias >= diasRequeridos && semanasConCobros >= semanasRequeridas && cobros >= cobrosRequeridos;
        }
    }

    public record Siguiente(int nivel, BigDecimal porcentajeCapacidad, int maxCuotas, BigDecimal tea,
                            boolean ofreceAval) {}
}
