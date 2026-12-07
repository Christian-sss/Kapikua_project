package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.seguridad.JwtCookieFilter;
import com.projects.kapikua_api.shared.seguridad.ValidadorJwt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import java.time.Clock;

/**
 * El monolito ya no emite sesiones: valida el JWT que emite identidad-service (cookie KAPIKUA_SESION, misma clave en
 * todos los servicios). Inicio y cierre de sesión se atienden en identidad. {@code /internal/**} lo protege
 * {@code InternalTokenFilter}.
 */
@Configuration
class SeguridadConfig {
    @Bean
    ValidadorJwt validadorJwt(@Value("${kapikua.jwt.secreto:}") String secreto, Clock clock) {
        return new ValidadorJwt(secreto, clock);
    }

    @Bean
    SecurityFilterChain configure(HttpSecurity http, ValidadorJwt validador) throws Exception {
        return http
                .sessionManagement(AbstractHttpConfigurer::disable)
                .securityContext(c -> c.securityContextRepository(new RequestAttributeSecurityContextRepository()))
                .requestCache(RequestCacheConfigurer::disable)
                // Las notificaciones de los proveedores no traen cookie ni token CSRF: se autentican con su firma (ADR-04).
                .csrf(c -> c.csrfTokenRepository(new CookieCsrfTokenRepository())
                        .ignoringRequestMatchers("/notificaciones/**", "/internal/**"))
                .authorizeHttpRequests(c -> c
                        .requestMatchers("/css/**", "/js/**", "/error").permitAll()
                        .requestMatchers("/notificaciones/**").permitAll()
                        // Rutas entre servicios: las protege InternalTokenFilter (X-Internal-Token), no la sesión.
                        .requestMatchers("/internal/**").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtCookieFilter(validador), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) ->
                        response.sendRedirect(request.getContextPath()
                                + (request.getAttribute(JwtCookieFilter.SESION_VENCIDA) != null
                                ? "/login?vencida" : "/login"))))
                .build();
    }
}
