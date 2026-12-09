package com.projects.kapikua_api.asistente.infrastructure.adapter.out.modelo;

import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Lee lo que devolvió el modelo y lo reduce a una {@link Interpretacion}: una acción de la lista, como mucho un monto y
 * unas cuotas, y una frase corta SIN cifras (si trae dígitos o es larga se descarta: las cifras las pone la tarjeta).
 * Lo que no se entiende es {@code Optional.empty()}, que se trata como falla del modelo.
 */
final class RespuestaDelModelo {
    static final int LARGO_MAXIMO_FRASE = 300;

    private RespuestaDelModelo() {}

    static Optional<Interpretacion> interpretar(JsonMapper json, String contenido) {
        if (contenido == null) return Optional.empty();
        var inicio = contenido.indexOf('{');
        var fin = contenido.lastIndexOf('}');
        if (inicio < 0 || fin <= inicio) return Optional.empty();
        try {
            JsonNode nodo = json.readTree(contenido.substring(inicio, fin + 1));
            if (!nodo.isObject() || !nodo.hasNonNull("accion")) return Optional.empty();
            var accion = Accion.desdeTexto(nodo.get("accion").asString());
            return Optional.of(new Interpretacion(accion, monto(nodo.get("monto")), cuotas(nodo.get("cuotas")),
                    frase(nodo.get("respuesta"))));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static BigDecimal monto(JsonNode nodo) {
        if (nodo == null || nodo.isNull() || !nodo.isNumber()) return null;
        return nodo.decimalValue();
    }

    private static Integer cuotas(JsonNode nodo) {
        return nodo == null || nodo.isNull() || !nodo.canConvertToInt() ? null : nodo.intValue();
    }

    private static String frase(JsonNode nodo) {
        if (nodo == null || !nodo.isString()) return null;
        var texto = nodo.asString().strip();
        if (texto.length() > LARGO_MAXIMO_FRASE || texto.chars().anyMatch(Character::isDigit)) return null;
        return texto;
    }
}
