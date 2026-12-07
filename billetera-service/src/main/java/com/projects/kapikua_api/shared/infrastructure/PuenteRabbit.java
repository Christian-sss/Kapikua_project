package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.evento.CobroRecibido;
import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import com.projects.kapikua_api.shared.mensajeria.PublicadorRabbit;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Publica en RabbitMQ los eventos de billetera que escuchan otros servicios: {@code TransaccionRegistrada} y
 * {@code DiferenciaConciliacion} (cumplimiento) y {@code CobroRecibido} (créditos, que registra la retención). Los
 * eventos de Spring siguen igual para los oyentes de aquí (el aviso en pantalla). {@code OperacionExternaActualizada}
 * no sale del servicio: solo refresca la pantalla por SSE. El envío ocurre después del commit.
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
    void alRecibirCobro(CobroRecibido evento) {
        publicador.publicar(evento);
    }

    @EventListener
    void alEncontrarDiferencia(DiferenciaConciliacion evento) {
        publicador.publicar(evento);
    }
}
