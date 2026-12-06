package com.projects.kapikua_api.billetera.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.billetera.application.port.in.SupervisionBilleteraUseCase;

import com.projects.kapikua_api.shared.evento.OperacionExternaActualizada;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import com.projects.kapikua_api.shared.puerto.Notificador;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/** Avisa en pantalla a los titulares de las dos billeteras cuando una operación ya quedó guardada. */
@Component
class AvisosBilletera {
    private final SupervisionBilleteraUseCase billeteras;
    private final Notificador notificador;

    AvisosBilletera(SupervisionBilleteraUseCase billeteras, Notificador notificador) {
        this.billeteras = billeteras;
        this.notificador = notificador;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void alRegistrarse(TransaccionRegistrada evento) {
        Stream.of(evento.billeteraOrigenId(), evento.billeteraDestinoId())
                .filter(Objects::nonNull)
                .distinct()
                .map(billeteras::titularDe)
                .flatMap(Optional::stream)
                .forEach(usuario -> notificador.notificar(usuario, Notificador.Aviso.BILLETERA));
    }

    /** Un retiro cambió de estado sin transacción nueva (enviado al banco o revertido): se refresca la pantalla. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void alActualizarse(OperacionExternaActualizada evento) {
        billeteras.titularDe(evento.billeteraId())
                .ifPresent(usuario -> notificador.notificar(usuario, Notificador.Aviso.BILLETERA));
    }
}
