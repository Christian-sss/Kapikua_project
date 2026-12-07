package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.OperacionesBilletera;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.model.Prestamo;
import com.projects.kapikua_api.credito.repository.OfertaRepository;
import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Último paso de todo cobro: devuelve el apartado que sobró, guarda el préstamo y avisa de sus pagos. Si con ese
 * cobro el préstamo quedó pagado, libera al aval en la misma transacción y avisa que se terminó de pagar, indicando
 * si el deudor aún le debe al aval lo que pagó por él.
 * Recibe siempre un préstamo que estaba activo al leerlo, así que si ahora está pagado es porque se saldó aquí.
 */
@Component
class CierreCobranza {
    private static final Logger log = LoggerFactory.getLogger(CierreCobranza.class);

    private final PrestamoRepository prestamos;
    private final OfertaRepository ofertas;
    private final OperacionesBilletera billetera;
    private final PublicadorCredito publicador;
    private final Clock clock;

    CierreCobranza(PrestamoRepository prestamos, OfertaRepository ofertas, OperacionesBilletera billetera,
                   PublicadorCredito publicador, Clock clock) {
        this.prestamos = prestamos;
        this.ofertas = ofertas;
        this.billetera = billetera;
        this.publicador = publicador;
        this.clock = clock;
    }

    /** {@code referencia}: la de la liberación del apartado en billetera, propia de este cobro (idempotente). */
    Result<Boolean, ErrorCredito> cerrar(Prestamo p, Dinero apartadoSobrante, String referencia) {
        var liberacion = apartadoSobrante.esCero() ? Result.<ErrorCredito>ok()
                : billetera.liberarApartado(p.getUsuarioId(), apartadoSobrante, referencia);
        return liberacion.map(ok -> {
            prestamos.guardar(p);
            publicador.pagosRegistrados(p);
            if (p.estaPagado()) {
                var debeAlAval = liberarAval(p);
                desactivarRetencion(p);
                publicador.prestamoPagado(p, debeAlAval);
            }
            return p.estaPagado();
        });
    }

    /**
     * CU-06: billetera deja de apartar para este préstamo. Si no responde, no se deshace el cobro: lo que billetera
     * aparte después lo devuelve {@code aplicarRetencion}, que ya no encuentra préstamo activo.
     */
    private void desactivarRetencion(Prestamo p) {
        if (billetera.desactivarRetencion(p.getUsuarioId(), p.getId()) instanceof Result.Err<Void, ErrorCredito> err) {
            log.warn("No se pudo desactivar la retención del préstamo {}: {}", p.getId(), err.error().mensaje());
        }
    }

    /** Libera al aval (RN-32) y dice si el deudor aún le debe lo que pagó (RN-33). */
    private boolean liberarAval(Prestamo p) {
        var oferta = ofertas.porId(p.getOfertaId()).orElseThrow();
        oferta.liberarAval(OffsetDateTime.now(clock));
        ofertas.guardar(oferta);
        return !oferta.deudaConAval().esCero();
    }
}
