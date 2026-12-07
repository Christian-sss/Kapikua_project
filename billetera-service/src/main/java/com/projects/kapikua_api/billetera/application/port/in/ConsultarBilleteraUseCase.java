package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

/** Búsqueda de billeteras por celular (la usan Crédito e Identidad). */
public interface ConsultarBilleteraUseCase {
    Optional<UsuarioId> usuarioPorCelular(String celular);

    boolean celularRegistrado(String celular);
}
