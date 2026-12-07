package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.seguridad.InternalTokenFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Comunicación interna: clientes REST hacia billetera-service (celular ya registrado) y hacia el monolito, que por
 * ahora aloja créditos (avales con préstamo vigente), y protección de las rutas {@code /internal/**} de identidad.
 */
@Configuration
class ClientesInternosConfig {
    @Bean
    @Qualifier("monolito")
    ClienteInterno monolito(@Value("${kapikua.monolito.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    @Bean
    @Qualifier("billetera")
    ClienteInterno billetera(@Value("${kapikua.billetera.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    @Bean
    FilterRegistrationBean<InternalTokenFilter> filtroTokenInterno(@Value("${kapikua.interno.token:}") String token) {
        var registro = new FilterRegistrationBean<>(new InternalTokenFilter(token));
        registro.addUrlPatterns("/internal/*");
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registro;
    }
}
