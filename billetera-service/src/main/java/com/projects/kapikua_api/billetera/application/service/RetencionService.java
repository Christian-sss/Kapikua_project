package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.in.RetencionUseCase;
import com.projects.kapikua_api.billetera.application.port.out.ApartadoRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.RetencionActivaRepositoryPort;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.RetencionActiva;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Retención para la cuota (CU-06). Créditos configura el porcentaje al desembolsar; en cada cobro billetera aparta ese
 * porcentaje en la misma transacción local, sin depender de que créditos responda, y lo informa en
 * {@code CobroRecibido}. Créditos registra la retención y devuelve lo que sobre de la cuota.
 */
@Service
public class RetencionService implements RetencionUseCase {
    private final BilleteraRepositoryPort billeteras;
    private final RetencionActivaRepositoryPort retenciones;
    private final ApartadoRepositoryPort apartados;
    private final Clock clock;

    public RetencionService(BilleteraRepositoryPort billeteras, RetencionActivaRepositoryPort retenciones,
                            ApartadoRepositoryPort apartados, Clock clock) {
        this.billeteras = billeteras;
        this.retenciones = retenciones;
        this.apartados = apartados;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Result<Void, ErrorBilletera> configurar(UsuarioId usuarioId, int porcentaje, Long prestamoId) {
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        retenciones.configurar(new RetencionActiva(billetera.get().getId(), porcentaje, prestamoId),
                OffsetDateTime.now(clock));
        return Result.ok();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Result<Void, ErrorBilletera> desactivar(UsuarioId usuarioId, Long prestamoId) {
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        retenciones.desactivar(billetera.get().getId(), prestamoId);
        return Result.ok();
    }

    /**
     * Aparta el porcentaje de la retención activa sobre un cobro recién guardado (hasta el saldo disponible). Se llama
     * dentro de la transacción del cobro; sin retención activa o con la billetera no activa no aparta nada.
     */
    Dinero apartarDelCobro(Long billeteraId, Long transaccionId, Dinero cobro) {
        var retencion = retenciones.deBilletera(billeteraId);
        if (retencion.isEmpty()) return Dinero.CERO;
        var monto = retencion.get().sobre(cobro);
        if (monto.esCero()) return Dinero.CERO;
        var billetera = billeteras.porId(billeteraId).orElseThrow();
        if (!(billetera.apartar(monto) instanceof Result.Ok<Dinero, ErrorBilletera> ok) || ok.valor().esCero()) {
            return Dinero.CERO;
        }
        billeteras.guardar(billetera);
        apartados.registrar("RET-" + transaccionId, billeteraId, ApartadoRepositoryPort.Tipo.RETENCION, ok.valor(),
                OffsetDateTime.now(clock));
        return ok.valor();
    }
}
