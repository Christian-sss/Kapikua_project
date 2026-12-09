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
 * Segundo adaptador del puerto {@link ModeloLenguaje} (ADR-22): cualquier servicio con el formato de chat de OpenAI
 * ({@code POST <url>/chat/completions}), como GitHub Models, Groq, OpenAI, Mistral u OpenRouter. La clave o el token
 * sale de {@code KAPIKUA_IA_API_KEY} y solo viaja en la cabecera Authorization; nunca se registra. Pide la respuesta
 * como objeto JSON y la acción solo puede ser una de la lista: lo demás se descarta igual que con Ollama.
 */
public class OpenAiModeloLenguaje implements ModeloLenguaje {
    private static final Logger log = LoggerFactory.getLogger(OpenAiModeloLenguaje.class);
    private static final Duration ESPERA_CONEXION = Duration.ofSeconds(3);

    private final HttpClient http;
    private final JsonMapper json;
    private final URI destino;
    private final String modelo;
    private final String clave;

    public OpenAiModeloLenguaje(String url, String modelo, String clave, JsonMapper json) {
        if (url == null || url.isBlank()) throw new IllegalStateException("KAPIKUA_IA_URL es obligatorio con el proveedor openai");
        if (modelo == null || modelo.isBlank()) throw new IllegalStateException("kapikua.ia.modelo es obligatorio con el proveedor openai");
        if (clave == null || clave.isBlank()) throw new IllegalStateException("KAPIKUA_IA_API_KEY es obligatorio con el proveedor openai");
        this.destino = URI.create(url.replaceAll("/+$", "") + "/chat/completions");
        this.modelo = modelo;
        this.clave = clave;
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(ESPERA_CONEXION).build();
        log.info("asistente.ia proveedor=openai destino={} modelo={} clave=si", destino.getHost(), modelo);
    }

    @Override
    public Result<Interpretacion, ErrorAsistente> interpretar(List<Mensaje> historial, Duration espera) {
        try {
            var peticion = HttpRequest.newBuilder(destino).timeout(espera)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + clave)
                    .POST(HttpRequest.BodyPublishers.ofString(cuerpo(historial), StandardCharsets.UTF_8)).build();
            var respuesta = http.send(peticion, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (respuesta.statusCode() / 100 != 2) {
                log.warn("asistente.ia estado={}", respuesta.statusCode());
                return Result.err(new ErrorAsistente.ModeloNoDisponible());
            }
            var contenido = json.readTree(respuesta.body()).path("choices").path(0).path("message").path("content").asString();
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
        return json.writeValueAsString(Map.of("model", modelo, "messages", PromptDelAsistente.mensajes(historial),
                "temperature", 0, "response_format", Map.of("type", "json_object")));
    }
}
