package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.seguridad.InternalTokenFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.util.List;

/**
 * Comunicación interna: clientes REST hacia billetera-service (celular ya registrado) y credito-service (avales con
 * préstamo vigente), y protección de las rutas {@code /internal/**} de identidad.
 */
@Configuration
class ClientesInternosConfig {
    @Bean
    @Qualifier("credito")
    ClienteInterno credito(@Value("${kapikua.credito.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    @Bean
    @Qualifier("billetera")
    ClienteInterno billetera(@Value("${kapikua.billetera.url}") String url, @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    /**
     * ADR-22: lo único que asistente-service puede pedir aquí con su token de solo lectura, y solo con GET (si el cliente otorgó el consentimiento ASISTENTE_IA).
     * Cualquier otra ruta interna, o cualquier POST, PUT o DELETE con ese token, responde 403.
     */
    static final List<String> CONSULTAS_DEL_ASISTENTE = List.of("/internal/consentimientos/{usuarioId}");

    @Bean
    FilterRegistrationBean<InternalTokenFilter> filtroTokenInterno(@Value("${kapikua.interno.token:}") String token,
            @Value("${kapikua.interno.token-asistente:}") String tokenAsistente) {
        var registro = new FilterRegistrationBean<>(new InternalTokenFilter(token, tokenAsistente, CONSULTAS_DEL_ASISTENTE));
        registro.addUrlPatterns("/internal/*");
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registro;
    }
}
