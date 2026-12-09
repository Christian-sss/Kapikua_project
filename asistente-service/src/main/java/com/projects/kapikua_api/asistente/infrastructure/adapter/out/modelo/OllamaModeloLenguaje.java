package com.projects.kapikua_api.asistente.infrastructure.adapter.out.modelo;

import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Primer adaptador del puerto {@link ModeloLenguaje} (ADR-22): Ollama, local en desarrollo (sin clave) o en la nube con
 * clave de API. La URL sale de {@code KAPIKUA_IA_URL} y la clave de {@code KAPIKUA_IA_API_KEY}; la clave solo viaja en la
 * cabecera Authorization y nunca se registra. Pide la respuesta como JSON con esquema: la acción solo puede ser una de la
 * lista. El texto del cliente se envía como dato, entre marcas, y el modelo no recibe tarjetas ni identificadores.
 */
public class OllamaModeloLenguaje implements ModeloLenguaje {
    private static final Logger log = LoggerFactory.getLogger(OllamaModeloLenguaje.class);
    private static final Duration ESPERA_CONEXION = Duration.ofSeconds(3);

    private final HttpClient http;
    private final JsonMapper json;
    private final URI destino;
    private final String modelo;
    private final String clave;

    public OllamaModeloLenguaje(String url, String modelo, String claveDeApi, JsonMapper json) {
        if (url == null || url.isBlank()) throw new IllegalStateException("KAPIKUA_IA_URL es obligatorio con el proveedor ollama");
        if (modelo == null || modelo.isBlank()) throw new IllegalStateException("kapikua.ia.modelo es obligatorio con el proveedor ollama");
        this.destino = URI.create(url.replaceAll("/+$", "") + "/api/chat");
        this.modelo = modelo;
        this.clave = claveDeApi == null || claveDeApi.isBlank() ? null : claveDeApi;
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(ESPERA_CONEXION).build();
        log.info("asistente.ia proveedor=ollama destino={} modelo={} clave={}", destino.getHost(), modelo,
                this.clave == null ? "no" : "si");
    }

    @Override
    public Result<Interpretacion, ErrorAsistente> interpretar(List<Mensaje> historial, Duration espera) {
        try {
            var peticion = HttpRequest.newBuilder(destino).timeout(espera)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(cuerpo(historial), StandardCharsets.UTF_8));
            if (clave != null) peticion.header("Authorization", "Bearer " + clave);
            var respuesta = http.send(peticion.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (respuesta.statusCode() / 100 != 2) {
                log.warn("asistente.ia estado={}", respuesta.statusCode());
                return Result.err(new ErrorAsistente.ModeloNoDisponible());
            }
            var contenido = json.readTree(respuesta.body()).path("message").path("content").asString();
            return RespuestaDelModelo.interpretar(json, contenido)
                    .<Result<Interpretacion, ErrorAsistente>>map(Result::ok)
                    .orElseGet(() -> {
                        log.warn("asistente.ia respuesta_no_entendida");
                        return Result.err(new ErrorAsistente.ModeloNoDisponible());
                    });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.err(new ErrorAsistente.ModeloNoDisponible());
        } catch (IOException | RuntimeException e) {
            // Solo el tipo de la falla: el mensaje de la excepción puede traer partes de la petición.
            log.warn("asistente.ia falla={}", e.getClass().getSimpleName());
            return Result.err(new ErrorAsistente.ModeloNoDisponible());
        }
    }

    String cuerpo(List<Mensaje> historial) {
        var mensajes = PromptDelAsistente.mensajes(historial);
        var acciones = PromptDelAsistente.nombresDeAcciones();
        var esquema = Map.of("type", "object",
                "properties", Map.of(
                        "accion", Map.of("type", "string", "enum", acciones),
                        "monto", Map.of("type", List.of("number", "null")),
                        "cuotas", Map.of("type", List.of("integer", "null")),
                        "respuesta", Map.of("type", List.of("string", "null"))),
                "required", List.of("accion"));
        return json.writeValueAsString(Map.of("model", modelo, "messages", mensajes, "stream", false,
                "format", esquema, "options", Map.of("temperature", 0)));
    }
}
