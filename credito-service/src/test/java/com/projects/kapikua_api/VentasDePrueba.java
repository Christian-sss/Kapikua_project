package com.projects.kapikua_api;

import com.projects.kapikua_api.credito.service.CobranzaService;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Una venta a un negocio de punta a punta, sin RabbitMQ: billetera (el doble) registra el pago y aparta la retención,
 * y créditos procesa el {@code CobroRecibido} como lo hace su oyente (una vez por evento, en su transacción).
 */
@Component
public class VentasDePrueba {
    private final BilleteraDePrueba billetera;
    private final CobranzaService cobranza;
    private final ConsumoIdempotente consumo;

    VentasDePrueba(BilleteraDePrueba billetera, CobranzaService cobranza, ConsumoIdempotente consumo) {
        this.billetera = billetera;
        this.cobranza = cobranza;
        this.consumo = consumo;
    }

    public BilleteraDePrueba.Venta vender(UsuarioId comprador, UsuarioId negocio, Dinero monto) {
        var venta = billetera.pagarANegocio(comprador, negocio, monto);
        consumo.procesar(UUID.randomUUID(), () ->
                cobranza.aplicarRetencion(negocio, venta.transaccionId(), monto, venta.apartado()));
        return venta;
    }
}
