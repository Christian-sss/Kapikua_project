package com.projects.kapikua_api.billetera.application.port.out;

import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.Celular;
import com.projects.kapikua_api.shared.UsuarioId;

import java.util.Optional;

/** Persistencia de billeteras (con bloqueo optimista del saldo). */
public interface BilleteraRepositoryPort {
    Optional<Billetera> porUsuario(UsuarioId usuarioId);

    Optional<Billetera> porCelular(Celular celular);

    Optional<Billetera> porId(Long billeteraId);

    boolean existeCelular(Celular celular);

    Billetera guardar(Billetera billetera);
}
