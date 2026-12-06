package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.EvaluacionCrediticia;
import com.projects.kapikua_api.credito.repository.OfertaRepository;
import com.projects.kapikua_api.credito.model.ReglasCredito;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.model.Oferta;
import com.projects.kapikua_api.evaluacion.application.port.in.ResultadoEvaluacion;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Component
class SoporteOfertas {
    private final OfertaRepository ofertas;
    private final EvaluacionCrediticia evaluacion;
    private final ReglasCreditoService reglas;
    private final EjecutorTransaccional ejecutor;
    private final Clock clock;

    SoporteOfertas(OfertaRepository ofertas, EvaluacionCrediticia evaluacion, ReglasCreditoService reglas,
                   EjecutorTransaccional ejecutor, Clock clock) {
        this.ofertas = ofertas;
        this.evaluacion = evaluacion;
        this.reglas = reglas;
        this.ejecutor = ejecutor;
        this.clock = clock;
    }

    OffsetDateTime ahora() { return OffsetDateTime.now(clock); }

    Result<ReglasCredito, ErrorCredito> reglas() {
        return reglas.vigentes(LocalDate.now(clock));
    }

    Result<Oferta, ErrorCredito> actualizada(Long ofertaId, UsuarioId usuario) {
        var leida = ofertas.porId(ofertaId);
        if (leida.isEmpty() || (usuario != null && !participa(leida.get(), usuario))) {
            return Result.err(new ErrorCredito.OfertaNoEncontrada());
        }
        return reglas().map(r -> {
            var plazo = r.plazoRespuestaAval();
            if (!leida.get().actualizarVencimientos(ahora(), clock.getZone(), plazo)) return leida.get();
            return ejecutor.ejecutar(() -> {
                var o = ofertas.porId(ofertaId).orElseThrow();
                o.actualizarVencimientos(ahora(), clock.getZone(), plazo);
                return ofertas.guardar(o);
            });
        });
    }

    Result<ResultadoEvaluacion, ErrorCredito> evaluacionDe(Oferta oferta) {
        return evaluacion.evaluacion(oferta.getEvaluacionId())
                .<Result<ResultadoEvaluacion, ErrorCredito>>map(Result::ok)
                .orElseGet(() -> Result.err(new ErrorCredito.OfertaNoEncontrada()));
    }

    private static boolean participa(Oferta o, UsuarioId usuario) {
        return o.getUsuarioId().equals(usuario)
                || o.getAvales().stream().anyMatch(a -> a.getUsuarioAvalId().equals(usuario));
    }
}
