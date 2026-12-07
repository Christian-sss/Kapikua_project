package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.evento.EventosCredito.AtrasoDetectado;
import com.projects.kapikua_api.shared.evento.EventosCredito.AvalReembolsado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PrestamoDesembolsado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PrestamoPagado;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Reenvía a RabbitMQ los eventos que ya no se escuchan dentro del monolito porque su consumidor salió a otro servicio
 * (cumplimiento escucha {@code TransaccionRegistrada} y {@code DiferenciaConciliacion}; evaluación escucha
 * {@code PrestamoDesembolsado}, {@code AtrasoDetectado}, {@code PrestamoPagado} y {@code AvalReembolsado}). Los eventos de Spring siguen
 * publicándose igual para los oyentes que quedan aquí (por ejemplo, el aviso en pantalla). El envío ocurre después del
 * commit.
 */
@Component
class PuenteRabbit {
    private final PublicadorRabbit publicador;

    PuenteRabbit(RabbitTemplate plantilla) {
        this.publicador = new PublicadorRabbit(plantilla);
    }

    @EventListener
    void alRegistrarOperacion(TransaccionRegistrada evento) {
        publicador.publicar(evento);
    }

    @EventListener
    void alEncontrarDiferencia(DiferenciaConciliacion evento) {
        publicador.publicar(evento);
    }

    @EventListener
    void alDesembolsar(PrestamoDesembolsado evento) {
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
