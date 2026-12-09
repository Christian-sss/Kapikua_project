package com.projects.kapikua_api.asistente.infrastructure.adapter.out.modelo;

import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;

/** Elige el proveedor del modelo con {@code kapikua.ia.proveedor}: "simulado" (por defecto) u "ollama". */
@Configuration
@ConditionalOnProperty(name = "kapikua.ia.proveedor", havingValue = "ollama")
class ModeloConfig {
    /**
     * {@code KAPIKUA_IA_URL}: Ollama local (http://localhost:11434, sin clave) o el servicio en la nube, con
     * {@code KAPIKUA_IA_API_KEY}. La clave solo se lee de la variable de entorno; nunca va en un archivo del repositorio.
     */
    @Bean
    ModeloLenguaje modeloLenguaje(@Value("${kapikua.ia.url:}") String url, @Value("${kapikua.ia.modelo:}") String modelo,
                                  @Value("${kapikua.ia.api-key:}") String clave, JsonMapper json, Clock clock,
                                  @Value("${kapikua.ia.circuito.umbral:5}") int umbral,
                                  @Value("${kapikua.ia.circuito.pausa:30s}") Duration pausa) {
        return new ModeloConCircuito(new OllamaModeloLenguaje(url, modelo, clave, json), clock, umbral, pausa);
    }
}
