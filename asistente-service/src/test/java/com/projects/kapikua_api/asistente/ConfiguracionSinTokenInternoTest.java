package com.projects.kapikua_api.asistente;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR-22: el asistente nunca conoce el token interno compartido (con él podría mover dinero). Valida lo que entra con
 * su propio token de borradores y consulta con su token de solo lectura.
 */
class ConfiguracionSinTokenInternoTest {
    @Test
    void laConfiguracionNoLeeElTokenInterno() throws IOException {
        var propiedades = new Properties();
        try (var entrada = getClass().getResourceAsStream("/application.properties")) {
            propiedades.load(entrada);
        }
        assertThat(propiedades).doesNotContainKey("kapikua.interno.token");
        assertThat(propiedades.values()).noneMatch(v -> v.toString().contains("KAPIKUA_TOKEN_INTERNO"));
        assertThat(propiedades.getProperty("kapikua.interno.token-asistente")).contains("KAPIKUA_TOKEN_ASISTENTE");
        assertThat(propiedades.getProperty("kapikua.borradores.token")).contains("KAPIKUA_TOKEN_BORRADORES");
    }

    @Test
    void dockerComposeNoLeDaElTokenInterno() throws IOException {
        var compose = Path.of("..", "docker-compose.yml");
        if (!Files.exists(compose)) return;
        var texto = Files.readString(compose);
        var inicio = texto.indexOf("\n  asistente-service:");
        var fin = texto.indexOf("\n  gateway:", inicio);
        assertThat(inicio).isPositive();
        var bloque = texto.substring(inicio, fin > inicio ? fin : texto.length());
        assertThat(bloque).doesNotContain("KAPIKUA_TOKEN_INTERNO:").contains("KAPIKUA_TOKEN_ASISTENTE:");
    }
}
