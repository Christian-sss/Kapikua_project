package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.projects.kapikua_api.shared.parametros.ParametrosCliente;
import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Comunicación interna de evaluación: clientes REST hacia identidad (datos y consentimientos), cumplimiento (parámetros
 * vigentes, con caché de 5 minutos) y el monolito (cobros de billetera).
 */
@Configuration
class ClientesInternosConfig {
    @Bean
    @Qualifier("identidad")
    ClienteInterno clienteIdentidad(@Value("${kapikua.identidad.url}") String url,
                                    @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    @Bean
    ClienteIdentidad identidadCliente(@Qualifier("identidad") ClienteInterno clienteIdentidad) {
        return new ClienteIdentidad(clienteIdentidad);
    }

    @Bean
    @Qualifier("cumplimiento")
    ClienteInterno clienteCumplimiento(@Value("${kapikua.cumplimiento.url}") String url,
                                       @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    @Bean
    ParametrosCliente parametrosCliente(@Qualifier("cumplimiento") ClienteInterno clienteCumplimiento, Clock clock) {
        return new ParametrosCliente(clienteCumplimiento, clock);
    }

    /** Billetera (cobros del cliente) sigue en el monolito. */
    @Bean
    @Qualifier("monolito")
    ClienteInterno clienteMonolito(@Value("${kapikua.monolito.url}") String url,
                                   @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    /** {@code EvaluacionEmitida} se publica dentro del servicio (nadie fuera lo escucha por ahora). */
    @Bean
    PublicadorEventos publicadorEventos(ApplicationEventPublisher publicador) {
        return publicador::publishEvent;
    }
}
