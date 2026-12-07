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

/**
 * Comunicación interna de credito-service: clientes REST hacia cumplimiento (parámetros vigentes, con caché de 5
 * minutos), billetera, evaluación e identidad, y protección de sus propias rutas {@code /internal/**} (avales y
 * reportes).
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

    /** Billetera (desembolso, cargos, apartados, reembolso al aval y retención): billetera-service. */
    @Bean
    @Qualifier("billetera")
    ClienteInterno clienteBilletera(@Value("${kapikua.billetera.url}") String url,
                                    @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    /** Evaluación crediticia (nivel, evaluación de solicitudes y de avales): evaluacion-service. */
    @Bean
    @Qualifier("evaluacion")
    ClienteInterno clienteEvaluacion(@Value("${kapikua.evaluacion.url}") String url,
                                     @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    @Bean
    @Qualifier("identidad")
    ClienteInterno clienteIdentidad(@Value("${kapikua.identidad.url}") String url,
                                    @Value("${kapikua.interno.token}") String token) {
        return new ClienteInterno(url, token);
    }

    /** Datos del usuario y consentimientos: identidad-service. */
    @Bean
    ClienteIdentidad identidadCliente(@Qualifier("identidad") ClienteInterno clienteIdentidad) {
        return new ClienteIdentidad(clienteIdentidad);
    }

    /** Códigos de un solo uso (transferencia, retiro, oferta, aval): los genera identidad-service. */
    @Bean
    CodigoUnSoloUso codigoUnSoloUso(@Qualifier("identidad") ClienteInterno clienteIdentidad) {
        return new CodigoUnSoloUsoCliente(clienteIdentidad);
    }

    @Bean
    FilterRegistrationBean<InternalTokenFilter> filtroTokenInterno(@Value("${kapikua.interno.token:}") String token) {
        var registro = new FilterRegistrationBean<>(new InternalTokenFilter(token));
        registro.addUrlPatterns("/internal/*");
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registro;
    }
}
