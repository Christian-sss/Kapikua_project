package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.seguridad.InternalTokenFilter;
import com.projects.kapikua_api.shared.seguridad.JwtCookieFilter;
import com.projects.kapikua_api.shared.seguridad.ValidadorJwt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import java.time.Clock;

/**
 * Cumplimiento no emite sesiones: valida el JWT que emite identidad (cookie KAPIKUA_SESION) y protege
 * {@code /internal/**} con el token interno. Inicio y cierre de sesión siguen en identidad.
 */
@Configuration
class SeguridadConfig {
    @Bean
    ValidadorJwt validadorJwt(@Value("${kapikua.jwt.secreto:}") String secreto, Clock clock) {
        return new ValidadorJwt(secreto, clock);
    }

    @Bean
    FilterRegistrationBean<InternalTokenFilter> filtroTokenInterno(@Value("${kapikua.interno.token:}") String token) {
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
                .csrf(c -> c.csrfTokenRepository(new CookieCsrfTokenRepository())
                        .ignoringRequestMatchers("/internal/**"))
                .authorizeHttpRequests(c -> c
                        .requestMatchers("/internal/**", "/css/**", "/js/**", "/error").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMINISTRADOR")
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtCookieFilter(validador), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) ->
                        response.sendRedirect(request.getContextPath()
                                + (request.getAttribute(JwtCookieFilter.SESION_VENCIDA) != null
                                ? "/login?vencida" : "/login"))))
                .build();
    }
}
