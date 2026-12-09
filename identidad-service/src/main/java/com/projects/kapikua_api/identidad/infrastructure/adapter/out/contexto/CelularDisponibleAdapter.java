package com.projects.kapikua_api.identidad.infrastructure.adapter.out.contexto;

import com.projects.kapikua_api.identidad.application.port.out.CelularDisponiblePort;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Durante el registro, pregunta a Billetera (por REST interno) si el celular ya tiene billetera. Si Billetera no
 * responde, el registro falla: aceptarlo sin saberlo podría dejar dos billeteras con el mismo celular.
 */
@Component
class CelularDisponibleAdapter implements CelularDisponiblePort {
    record Registrado(boolean registrado) {}

    private final ClienteInterno billetera;

    CelularDisponibleAdapter(@Qualifier("billetera") ClienteInterno billetera) {
        this.billetera = billetera;
    }

    @Override
    public boolean estaLibre(String celular) {
        return switch (billetera.get("/internal/billeteras/celulares/{celular}", Registrado.class, celular)) {
            case Result.Ok<Registrado, ErrorInterno> ok -> !ok.valor().registrado();
            case Result.Err<Registrado, ErrorInterno> err -> throw new IllegalStateException(
                    "No se pudo consultar el celular en billetera (" + err.error().tipo() + ", " + err.error().estado() + ")");
        };
    }
}
