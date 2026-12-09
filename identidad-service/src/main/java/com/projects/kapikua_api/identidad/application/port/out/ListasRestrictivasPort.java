package com.projects.kapikua_api.identidad.application.port.out;

/** Listas restrictivas (simuladas, OD-02): quien figura en ellas no puede registrarse. */
public interface ListasRestrictivasPort {
    boolean figuraEnListas(String dni);
}
