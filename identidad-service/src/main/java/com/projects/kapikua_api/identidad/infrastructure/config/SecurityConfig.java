package com.projects.kapikua_api.identidad.infrastructure.config;

import com.projects.kapikua_api.identidad.application.port.in.ValidarSesionUseCase;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

@Configuration
public class SecurityConfig {
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public SecurityFilterChain configure(HttpSecurity http,
                                         ValidarSesionUseCase sesiones,
                                         CookieSesion cookie) throws Exception {
        var repositorioContexto = new RequestAttributeSecurityContextRepository();
        return http
                .sessionManagement(AbstractHttpConfigurer::disable)
                .securityContext(c -> c.securityContextRepository(repositorioContexto))
                .requestCache(RequestCacheConfigurer::disable)
                .csrf(c -> c.csrfTokenRepository(new CookieCsrfTokenRepository())
                        .ignoringRequestMatchers("/internal/**"))
                .authorizeHttpRequests(c -> c
                        .requestMatchers("/", "/inicio", "/registro", "/login", "/css/**", "/js/**", "/error").permitAll()
                        // Rutas entre servicios: las protege InternalTokenFilter (X-Internal-Token), no la sesión.
                        .requestMatchers("/internal/**").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMINISTRADOR")
                        // ADR-22: el consentimiento del asistente es de los clientes; un administrador recibe 403.
                        .requestMatchers("/asistente/**").hasRole("CLIENTE")
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtCookieFilter(sesiones, cookie, repositorioContexto),
                        UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) ->
                        response.sendRedirect(request.getContextPath()
                                + (request.getAttribute(JwtCookieFilter.SESION_VENCIDA) != null
                                ? "/login?vencida" : "/login"))))
                .logout(l -> l
                        .logoutUrl("/logout")
                        .addLogoutHandler((request, response, auth) -> cookie.borrar(request, response))
                        .logoutSuccessUrl("/login?salir"))
                .build();
    }
}
