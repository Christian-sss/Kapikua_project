package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Clientes REST hacia billetera-service (supervisión, bloqueo, conciliación y los datos de los reportes de clientes,
 * transacciones y conciliación) y hacia el monolito, que por ahora aloja créditos (datos de los reportes de créditos y
 * cobranza). Los clientes {@code ...Lento} son para los reportes y la conciliación manual, que tardan más que una
 * consulta corriente.
 */
@Configuration
class ClientesInternosConfig {
    static final Duration ESPERA_LARGA = Duration.ofSeconds(60);

    @Bean
    @Qualifier("billetera")
    ClienteInterno billetera(@Value("${kapikua.billetera.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    @Bean
    @Qualifier("billeteraLento")
    ClienteInterno billeteraLento(@Value("${kapikua.billetera.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token, ESPERA_LARGA);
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
