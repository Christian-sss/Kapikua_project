package com.projects.kapikua_api.administracion;

import java.util.Collection;
import java.util.Map;

/** Nivel crediticio de los clientes que ya tienen historial, para los reportes (lo conoce evaluacion-service). */
public interface NivelesClientes {
    Map<Long, Integer> de(Collection<Long> usuarioIds);
}
