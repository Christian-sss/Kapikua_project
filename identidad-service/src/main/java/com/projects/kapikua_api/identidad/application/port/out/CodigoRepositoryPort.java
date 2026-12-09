package com.projects.kapikua_api.identidad.application.port.out;

import com.projects.kapikua_api.identidad.domain.model.CodigoEmitido;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.CodigoError;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.Proposito;

import java.util.Optional;
import java.util.function.Function;

/** Los códigos de un solo uso vigentes: uno por usuario y propósito (el nuevo reemplaza al anterior). */
public interface CodigoRepositoryPort {
    void guardar(UsuarioId usuarioId, Proposito proposito, CodigoEmitido codigo);

    /**
     * Aplica la regla al código vigente (o a ninguno) de forma atómica: dos validaciones a la vez no pueden saltarse el
     * límite de intentos. Si después de la regla el código quedó anulado, se descarta.
     */
    Result<Void, CodigoError> verificar(UsuarioId usuarioId, Proposito proposito,
                                        Function<Optional<CodigoEmitido>, Result<Void, CodigoError>> regla);
}
