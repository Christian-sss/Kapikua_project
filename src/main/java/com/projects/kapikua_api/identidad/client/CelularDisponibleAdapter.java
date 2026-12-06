package com.projects.kapikua_api.identidad.client;

import com.projects.kapikua_api.billetera.application.port.in.ConsultarBilleteraUseCase;
import org.springframework.stereotype.Component;

/** Durante el registro, pregunta a Billetera si el celular ya tiene billetera. */
@Component
class CelularDisponibleAdapter implements CelularDisponible {
    private final ConsultarBilleteraUseCase billeteras;

    CelularDisponibleAdapter(ConsultarBilleteraUseCase billeteras) {
        this.billeteras = billeteras;
    }

    @Override
    public boolean estaLibre(String celular) {
        return !billeteras.celularRegistrado(celular);
    }
}
