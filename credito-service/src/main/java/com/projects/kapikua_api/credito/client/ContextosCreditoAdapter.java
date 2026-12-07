package com.projects.kapikua_api.credito.client;

import com.projects.kapikua_api.credito.client.ClientesCredito;
import com.projects.kapikua_api.shared.identidad.DatosIdentidad;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
class ClientesCreditoAdapter implements ClientesCredito {
    private final ClienteIdentidad identidad;

    ClientesCreditoAdapter(ClienteIdentidad identidad) {
        this.identidad = identidad;
    }

    @Override
    public void otorgarConsentimientosDeSolicitud(UsuarioId usuarioId) {
        identidad.otorgarConsentimiento(usuarioId, TipoConsentimiento.EVALUACION_CON_BILLETERA);
        identidad.otorgarConsentimiento(usuarioId, TipoConsentimiento.ENVIO_DATOS_EFA);
    }

    @Override
    public void otorgarConsentimientoDeGarantia(UsuarioId avalId) {
        identidad.otorgarConsentimiento(avalId, TipoConsentimiento.GARANTIA_AVAL);
    }

    @Override
    public Optional<String> dni(UsuarioId usuarioId) {
        return identidad.porId(usuarioId).map(DatosIdentidad::dni);
    }

    @Override
    public String nombreEnmascarado(UsuarioId usuarioId) {
        return identidad.nombreEnmascarado(usuarioId);
    }
}
