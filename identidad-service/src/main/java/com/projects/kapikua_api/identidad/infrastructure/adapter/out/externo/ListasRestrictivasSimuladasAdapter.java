package com.projects.kapikua_api.identidad.infrastructure.adapter.out.externo;

import com.projects.kapikua_api.identidad.application.port.out.ListasRestrictivasPort;
import org.springframework.stereotype.Component;

/** Listas restrictivas simuladas (OD-02): un DNI que termina en «666» figura en ellas. */
@Component
class ListasRestrictivasSimuladasAdapter implements ListasRestrictivasPort {
    @Override
    public boolean figuraEnListas(String dni) {
        return dni != null && dni.endsWith("666");
    }
}
