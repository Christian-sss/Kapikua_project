package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.evento.EventosCredito.AtrasoDetectado;
import com.projects.kapikua_api.shared.evento.EventosCredito.AvalReembolsado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PagoRegistrado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PrestamoDesembolsado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PrestamoPagado;
import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Publica en RabbitMQ los eventos de créditos ({@code EventosCredito}); evaluación escucha {@code PrestamoDesembolsado},
 * {@code AtrasoDetectado}, {@code PrestamoPagado} y {@code AvalReembolsado}. Los eventos de Spring siguen publicándose
 * igual para los oyentes de este servicio (el aviso en pantalla y el aviso de pagos a la entidad aliada). El envío
 * ocurre después del commit.
 */
@Component
class PuenteRabbit {
    private final PublicadorRabbit publicador;

    PuenteRabbit(RabbitTemplate plantilla) {
        this.publicador = new PublicadorRabbit(plantilla);
    }

    @EventListener
    void alDesembolsar(PrestamoDesembolsado evento) {
        publicador.publicar(evento);
    }

    @EventListener
    void alRegistrarPago(PagoRegistrado evento) {
        publicador.publicar(evento);
    }

    @EventListener
    void alDetectarAtraso(AtrasoDetectado evento) {
        publicador.publicar(evento);
    }

    @EventListener
    void alPagarseElPrestamo(PrestamoPagado evento) {
        publicador.publicar(evento);
    }

    @EventListener
    void alReembolsarAlAval(AvalReembolsado evento) {
        publicador.publicar(evento);
    }
}
