package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.shared.UsuarioId;

/** Datos del titular que la billetera muestra en vistas previas y comprobantes. */
public interface IdentidadTitular {
    String nombreEnmascarado(UsuarioId usuarioId);

    /** RN-35: el banco valida que la cuenta de destino sea de este DNI. */
    String dni(UsuarioId usuarioId);
}
