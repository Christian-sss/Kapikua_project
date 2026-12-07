package com.projects.kapikua_api.evaluacion.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.evaluacion.application.port.out.CobrosCliente;
import com.projects.kapikua_api.evaluacion.application.port.out.IdentidadCliente;
import com.projects.kapikua_api.evaluacion.domain.model.CobrosDelPeriodo;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Los cobros del cliente los entrega billetera (hoy en el monolito) por
 * {@code GET /internal/billeteras/usuarios/{id}/cobros}. 404: el usuario no tiene billetera. Cualquier otra falla sube
 * como excepción: sin los cobros no se puede evaluar (antes subía una falla de base de datos).
 */
@Component
class CobrosClienteAdapter implements CobrosCliente {
    record CobrosDto(int semanas, BigDecimal totalCobrado, int semanasConCobros, int cantidadCobros,
                     int pagadoresDistintos, long diasAntiguedad) {}

    private final ClienteInterno billetera;

    CobrosClienteAdapter(@Qualifier("monolito") ClienteInterno billetera) {
        this.billetera = billetera;
    }

    @Override
    public Optional<CobrosDelPeriodo> delPeriodo(UsuarioId usuarioId, LocalDate fechaSolicitud, int semanas) {
        return switch (billetera.get("/internal/billeteras/usuarios/{id}/cobros?fecha={fecha}&semanas={semanas}",
                CobrosDto.class, usuarioId.valor(), fechaSolicitud.toString(), semanas)) {
            case Result.Ok<CobrosDto, ErrorInterno> ok -> Optional.of(new CobrosDelPeriodo(ok.valor().semanas(),
                    Dinero.de(ok.valor().totalCobrado()), ok.valor().semanasConCobros(), ok.valor().cantidadCobros(),
                    ok.valor().pagadoresDistintos(), ok.valor().diasAntiguedad()));
            case Result.Err<CobrosDto, ErrorInterno> err -> {
                if (err.error().estado() == 404) yield Optional.empty();
                throw new IllegalStateException("No se pudieron leer los cobros de billetera: " + err.error().mensaje());
            }
        };
    }
}

@Component
class IdentidadClienteAdapter implements IdentidadCliente {
    private final ClienteIdentidad identidad;

    IdentidadClienteAdapter(ClienteIdentidad identidad) {
        this.identidad = identidad;
    }

    @Override
    public Optional<DatosCliente> datos(UsuarioId usuarioId) {
        return identidad.porId(usuarioId).map(d -> new DatosCliente(d.dni(), d.identidadValidada()));
    }

    @Override
    public boolean autorizoEvaluacionConBilletera(UsuarioId usuarioId) {
        return identidad.consentimientoVigente(usuarioId, TipoConsentimiento.EVALUACION_CON_BILLETERA);
    }
}
