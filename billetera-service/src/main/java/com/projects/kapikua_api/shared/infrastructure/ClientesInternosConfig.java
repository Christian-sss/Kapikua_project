package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.projects.kapikua_api.shared.identidad.CodigoUnSoloUsoCliente;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso;
import com.projects.kapikua_api.shared.parametros.ParametrosCliente;
import com.projects.kapikua_api.shared.seguridad.InternalTokenFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.time.Clock;
import java.util.List;

/**
 * Comunicación interna de billetera: parámetros vigentes de cumplimiento-service (caché de 5 minutos), datos del
 * usuario y códigos de un solo uso de identidad-service, y nivel crediticio de evaluacion-service (reporte de
 * clientes). Protege sus propias rutas {@code /internal/**} con {@code X-Internal-Token}.
 */
@Configuration
class ClientesInternosConfig {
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

    /** Códigos de un solo uso de la transferencia y el retiro: los genera identidad-service. */
    @Bean
    CodigoUnSoloUso codigoUnSoloUso(@Qualifier("identidad") ClienteInterno clienteIdentidad) {
        return new CodigoUnSoloUsoCliente(clienteIdentidad);
    }

    @Bean
    @Qualifier("evaluacion")
    ClienteInterno clienteEvaluacion(@Value("${kapikua.evaluacion.url}") String url,
                                     @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    /**
     * ADR-22: lo único que asistente-service puede pedir aquí con su token de solo lectura, y solo con GET (saldo y movimientos del cliente).
     * Cualquier otra ruta interna, o cualquier POST, PUT o DELETE con ese token, responde 403.
     */
    static final List<String> CONSULTAS_DEL_ASISTENTE = List.of("/internal/billeteras/usuarios/{usuarioId}/resumen");

    @Bean
    FilterRegistrationBean<InternalTokenFilter> filtroTokenInterno(@Value("${kapikua.interno.token:}") String token,
            @Value("${kapikua.interno.token-asistente:}") String tokenAsistente) {
        var registro = new FilterRegistrationBean<>(new InternalTokenFilter(token, tokenAsistente, CONSULTAS_DEL_ASISTENTE));
        registro.addUrlPatterns("/internal/*");
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registro;
    }
}
