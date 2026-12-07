package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Clientes REST hacia el monolito, que por ahora aloja billetera y los datos de los reportes
 * ({@code /internal/**}). {@code monolitoLento} es para los reportes y la conciliación manual, que tardan más que una
 * consulta corriente.
 */
@Configuration
class ClientesInternosConfig {
    static final Duration ESPERA_LARGA = Duration.ofSeconds(60);

    @Bean
    @Qualifier("monolito")
    ClienteInterno monolito(@Value("${kapikua.monolito.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    /** Datos del usuario: identidad-service. */
    @Bean
    ClienteIdentidad clienteIdentidad(@Value("${kapikua.identidad.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteIdentidad(new ClienteInterno(url, token));
    }

    @Bean
    @Qualifier("monolitoLento")
    ClienteInterno monolitoLento(@Value("${kapikua.monolito.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token, ESPERA_LARGA);
    }
}
