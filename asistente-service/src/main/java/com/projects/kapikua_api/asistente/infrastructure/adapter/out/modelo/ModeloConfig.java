package com.projects.kapikua_api.asistente.infrastructure.adapter.out.modelo;

import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;

/**
 * Elige el proveedor del modelo con {@code kapikua.ia.proveedor}: "simulado" (por defecto), "ollama" u "openai"
 * (cualquier servicio con el formato de chat de OpenAI, como GitHub Models). Los reales van con interruptor de circuito.
 * La clave solo se lee de {@code KAPIKUA_IA_API_KEY}; nunca va en un archivo del repositorio.
 */
@Configuration
class ModeloConfig {
    @Bean
    @ConditionalOnProperty(name = "kapikua.ia.proveedor", havingValue = "ollama")
    ModeloLenguaje modeloOllama(@Value("${kapikua.ia.url:}") String url, @Value("${kapikua.ia.modelo:}") String modelo,
                                @Value("${kapikua.ia.api-key:}") String clave, JsonMapper json, Clock clock,
                                @Value("${kapikua.ia.circuito.umbral:5}") int umbral,
                                @Value("${kapikua.ia.circuito.pausa:30s}") Duration pausa) {
        return new ModeloConCircuito(new OllamaModeloLenguaje(url, modelo, clave, json), clock, umbral, pausa);
    }

    @Bean
    @ConditionalOnProperty(name = "kapikua.ia.proveedor", havingValue = "openai")
    ModeloLenguaje modeloOpenAi(@Value("${kapikua.ia.url:}") String url, @Value("${kapikua.ia.modelo:}") String modelo,
                                @Value("${kapikua.ia.api-key:}") String clave, JsonMapper json, Clock clock,
                                @Value("${kapikua.ia.circuito.umbral:5}") int umbral,
                                @Value("${kapikua.ia.circuito.pausa:30s}") Duration pausa) {
        return new ModeloConCircuito(new OpenAiModeloLenguaje(url, modelo, clave, json), clock, umbral, pausa);
    }
}
