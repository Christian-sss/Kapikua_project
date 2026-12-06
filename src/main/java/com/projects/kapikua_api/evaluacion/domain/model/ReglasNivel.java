package com.projects.kapikua_api.evaluacion.domain.model;

import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;

/**
 * Escalera de niveles (RN-14). El nivel 0 es de arranque: su monto lo acota un tope fijo, sin aval o con aval.
 * Hasta {@code nivelMaxConAval} el aval es opcional y mejora la oferta; en esos niveles, desde el 1, sin aval
 * solo se aplica {@code porcentajeSinAval} del porcentaje del nivel (RN-13).
 */
public record ReglasNivel(
        Map<Integer, CondicionesNivel> niveles,
        int nivelMaxConAval,
        int diasAtrasoMaxParaSubir,
        int diasAtrasoBajaNivel,
        int diasAtrasoBloqueo,
        BigDecimal porcentajeSinAval,
        TopesArranque topesArranque
) {
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    /** Topes fijos del nivel 0 (RN-13): S/ 150 sin aval y S/ 300 con aval. */
    public record TopesArranque(Dinero sinAval, Dinero conAval) {
        public TopesArranque {
            Objects.requireNonNull(sinAval);
            Objects.requireNonNull(conAval);
            if (conAval.menorQue(sinAval)) {
                throw new IllegalArgumentException("El tope con aval del nivel 0 no puede ser menor que el tope sin aval");
            }
        }

        public Dinero tope(boolean conAval) {
            return conAval ? this.conAval : sinAval;
        }
    }

    public ReglasNivel(Map<Integer, CondicionesNivel> niveles, int nivelMaxConAval, int diasAtrasoMaxParaSubir,
                       int diasAtrasoBajaNivel, int diasAtrasoBloqueo) {
        this(niveles, nivelMaxConAval, diasAtrasoMaxParaSubir, diasAtrasoBajaNivel, diasAtrasoBloqueo, CIEN, null);
    }

    public ReglasNivel {
        niveles = Map.copyOf(niveles);
        Objects.requireNonNull(porcentajeSinAval);
        if (niveles.isEmpty()) {
            throw new IllegalArgumentException("Falta la configuración del nivel 1");
        }
        var minimo = Collections.min(niveles.keySet());
        var maximo = Collections.max(niveles.keySet());
        if (minimo > 1 || minimo < 0) {
            throw new IllegalArgumentException("La escalera debe empezar en el nivel 0 o en el 1");
        }
        for (int nivel = minimo; nivel <= maximo; nivel++) {
            var condiciones = niveles.get(nivel);
            if (condiciones == null || condiciones.nivel() != nivel) {
                throw new IllegalArgumentException("Configuración inconsistente para el nivel " + nivel);
            }
        }
        if (minimo == 0 && topesArranque == null) {
            throw new IllegalArgumentException("El nivel 0 necesita sus topes sin aval y con aval");
        }
        if (porcentajeSinAval.signum() <= 0 || porcentajeSinAval.compareTo(CIEN) > 0) {
            throw new IllegalArgumentException("El porcentaje sin aval debe estar entre 0 y 100");
        }
    }

    public CondicionesNivel nivel(int nivel) {
        var condiciones = niveles.get(nivel);
        if (condiciones == null) throw new IllegalArgumentException("Nivel sin parámetros: " + nivel);
        return condiciones;
    }

    public int nivelMinimo() {
        return Collections.min(niveles.keySet());
    }

    public int nivelMaximo() {
        return Collections.max(niveles.keySet());
    }

    /** En este nivel se ofrece, además de la oferta sin aval, una oferta mejorada con aval (RN-21). */
    public boolean ofreceAval(int nivel) {
        return nivel <= nivelMaxConAval;
    }

    public boolean esArranque(int nivel) {
        return nivel == 0 && topesArranque != null;
    }
}
