package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.Transaccion;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.shared.evento.CobroRecibido;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import org.springframework.stereotype.Component;

/**
 * Avisa al resto del sistema de cada transacción guardada: Cumplimiento evalúa alertas con TransaccionRegistrada y
 * Crédito registra la retención con CobroRecibido. Se llama dentro de la misma transacción que guarda la operación:
 * en un cobro, la retención activa se aparta aquí mismo y el evento lleva lo apartado (CU-06).
 */
@Component
public class PublicadorTransacciones {
    private final PublicadorEventos publicador;
    private final BilleteraRepositoryPort billeteras;
    private final RetencionService retencion;

    public PublicadorTransacciones(PublicadorEventos publicador, BilleteraRepositoryPort billeteras,
                                   RetencionService retencion) {
        this.publicador = publicador;
        this.billeteras = billeteras;
        this.retencion = retencion;
    }

    public void publicar(Transaccion t) {
        if (t.id() == null) throw new IllegalStateException("La transacción aún no se ha guardado");
        var origen = t.movimientos().stream().filter(m -> m.monto().signum() < 0)
                .map(Transaccion.Movimiento::billeteraId).findFirst().orElse(null);
        var destino = t.movimientos().stream().filter(m -> m.monto().signum() > 0)
                .map(Transaccion.Movimiento::billeteraId).findFirst().orElse(null);

        publicador.publicar(new TransaccionRegistrada(t.id(), t.tipo().codigo(), t.monto(), origen, destino, t.fecha()));
        if (t.tipo().generaCobroRecibido() && destino != null) {
            billeteras.porId(destino).map(Billetera::getUsuarioId).ifPresent(usuario -> {
                var apartado = retencion.apartarDelCobro(destino, t.id(), t.monto());
                publicador.publicar(new CobroRecibido(usuario, destino, t.id(), t.monto(), apartado));
            });
        }
    }
}
