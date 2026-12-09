package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.seguridad.InternalTokenFilter;
import com.projects.kapikua_api.shared.seguridad.JwtCookieFilter;
import com.projects.kapikua_api.shared.seguridad.ValidadorJwt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import java.time.Clock;

/**
 * El asistente no emite sesiones: valida el JWT que emite identidad (cookie KAPIKUA_SESION) y solo atiende el rol CLIENTE
 * (ADR-12 y ADR-22): una sesión de administrador recibe 403. Su única ruta interna es la lectura de borradores, que
 * piden billetera y créditos con un token propio (KAPIKUA_TOKEN_BORRADORES). El asistente nunca conoce el token
 * interno compartido: si lo tuviera para validar, también podría usarlo para mover dinero.
 */
@Configuration
class SeguridadConfig {
    @Bean
    ValidadorJwt validadorJwt(@Value("${kapikua.jwt.secreto:}") String secreto, Clock clock) {
        return new ValidadorJwt(secreto, clock);
    }

    @Bean
    FilterRegistrationBean<InternalTokenFilter> filtroBorradores(@Value("${kapikua.borradores.token:}") String token,
            @Value("${kapikua.interno.token-asistente:}") String tokenAsistente) {
        if (token != null && !token.isBlank() && token.equals(tokenAsistente)) {
            throw new IllegalStateException("KAPIKUA_TOKEN_BORRADORES debe ser distinto de KAPIKUA_TOKEN_ASISTENTE (ADR-22)");
        }
        var registro = new FilterRegistrationBean<>(new InternalTokenFilter(token));
        registro.addUrlPatterns("/internal/*");
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registro;
    }

    @Bean
    SecurityFilterChain configure(HttpSecurity http, ValidadorJwt validador) throws Exception {
        return http
                .sessionManagement(AbstractHttpConfigurer::disable)
                .securityContext(c -> c.securityContextRepository(new RequestAttributeSecurityContextRepository()))
                .requestCache(RequestCacheConfigurer::disable)
                .csrf(c -> c.csrfTokenRepository(new CookieCsrfTokenRepository()).ignoringRequestMatchers("/internal/**"))
                .authorizeHttpRequests(c -> c
                        .requestMatchers("/css/**", "/js/**", "/error").permitAll()
                        // La protege InternalTokenFilter (X-Internal-Token), no la sesión.
                        .requestMatchers(HttpMethod.GET, "/internal/borradores/*").permitAll()
                        .requestMatchers("/asistente", "/asistente/**").hasRole("CLIENTE")
                        .anyRequest().denyAll())
                .addFilterBefore(new JwtCookieFilter(validador), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) ->
                        response.sendRedirect(request.getContextPath()
                                + (request.getAttribute(JwtCookieFilter.SESION_VENCIDA) != null
                                ? "/login?vencida" : "/login"))))
                .build();
    }
}
