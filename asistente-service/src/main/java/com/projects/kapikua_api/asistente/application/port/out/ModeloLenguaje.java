package com.projects.kapikua_api.asistente.application.port.out;

import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;

import java.time.Duration;
import java.util.List;

/**
 * Modelo de lenguaje (ADR-22): un adaptador por proveedor. Recibe solo el texto de la conversación (nunca las tarjetas
 * con cifras, ni DNI, celular, nombres completos o el id del cliente) y devuelve qué acción de la lista entendió.
 * {@code espera} es el tiempo que el adaptador puede tardar.
 */
public interface ModeloLenguaje {
    Result<Interpretacion, ErrorAsistente> interpretar(List<Mensaje> historial, Duration espera);
}
