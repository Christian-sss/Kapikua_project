package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.parametros.ParametrosCliente;
import com.projects.kapikua_api.shared.seguridad.InternalTokenFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.time.Clock;

/**
 * Comunicación interna del monolito con los servicios ya extraídos: cliente REST hacia cumplimiento-service (de donde
 * salen los parámetros vigentes, con caché de 5 minutos) y protección de sus propias rutas {@code /internal/**}.
 */
@Configuration
class ClientesInternosConfig {
    @Bean
    ClienteInterno clienteCumplimiento(@Value("${kapikua.cumplimiento.url}") String url,
                                       @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    @Bean
    ParametrosCliente parametrosCliente(ClienteInterno clienteCumplimiento, Clock clock) {
        return new ParametrosCliente(clienteCumplimiento, clock);
    }

    @Bean
    FilterRegistrationBean<InternalTokenFilter> filtroTokenInterno(@Value("${kapikua.interno.token:}") String token) {
        var registro = new FilterRegistrationBean<>(new InternalTokenFilter(token));
        registro.addUrlPatterns("/internal/*");
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registro;
    }
}
