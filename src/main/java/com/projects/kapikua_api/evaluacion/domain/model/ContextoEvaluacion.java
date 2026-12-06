package com.projects.kapikua_api.evaluacion.domain.model;

import com.projects.kapikua_api.evaluacion.domain.model.Evaluacion.DetalleScore;
import com.projects.kapikua_api.evaluacion.domain.model.ReglasScore.ReglasRecomendacion;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;

public record ContextoEvaluacion(
        UsuarioId usuarioId,
        SolicitudCredito solicitud,
        InformeCentral central,
        DetalleScore detalleScore,
        ReglasRecomendacion reglas,
        OffsetDateTime fecha,
        Optional<OfertaViable> ofertaViable,
        Optional<String> motivoEliminatorio
) {
    public OfertaViable oferta() {
        return ofertaViable.orElseThrow();
    }

    /** Monto de la oferta mejorada con aval, si el nivel la permite y mejora la oferta sin aval (RN-13, RN-21). */
    public Optional<Dinero> montoConAval() {
        return ofertaViable.flatMap(OfertaViable::montoConAval);
    }

    public boolean requiereAjustePorRiesgo() {
        return requiereAjustePorRiesgo(detalleScore.puntaje(), central.clasificacion(), reglas);
    }

    public static boolean requiereAjustePorRiesgo(int score, ClasificacionSbs clasificacion,
                                                  ReglasRecomendacion reglas) {
        return score < reglas.scoreApto() || clasificacion == ClasificacionSbs.CPP;
    }

    public record OfertaViable(CondicionesSugeridas condiciones, Dinero cuotaMinima, Optional<Dinero> montoConAval) {
        public OfertaViable {
            Objects.requireNonNull(condiciones);
            Objects.requireNonNull(montoConAval);
        }

        public boolean cuotaInsuficiente() {
            return condiciones.cuota().menorQue(cuotaMinima);
        }

        /** El mayor monto que se ofrece: con aval si existe esa opción; si no, sin aval. */
        public Dinero mejorMonto() {
            return montoConAval.orElse(condiciones.monto());
        }
    }
}
