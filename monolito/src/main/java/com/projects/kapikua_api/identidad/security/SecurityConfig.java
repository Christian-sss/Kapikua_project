package com.projects.kapikua_api.identidad.security;

import com.projects.kapikua_api.identidad.repository.UsuarioRepository;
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
                                         JwtServicio jwt,
                                         CookieSesion cookie,
                                         UsuarioRepository usuarios) throws Exception {
        var repositorioContexto = new RequestAttributeSecurityContextRepository();
        return http
                .sessionManagement(AbstractHttpConfigurer::disable)
                .securityContext(c -> c.securityContextRepository(repositorioContexto))
                .requestCache(RequestCacheConfigurer::disable)
                // Las notificaciones de los proveedores no traen cookie ni token CSRF: se autentican con su firma (ADR-04).
                .csrf(c -> c.csrfTokenRepository(new CookieCsrfTokenRepository())
                        .ignoringRequestMatchers("/notificaciones/**", "/internal/**"))
                .authorizeHttpRequests(c -> c
                        .requestMatchers("/", "/registro", "/login", "/css/**", "/js/**", "/error").permitAll()
                        .requestMatchers("/notificaciones/**").permitAll()
                        // Rutas entre servicios: las protege InternalTokenFilter (X-Internal-Token), no la sesión.
                        .requestMatchers("/internal/**").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMINISTRADOR")
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtCookieFilter(jwt, cookie, usuarios, repositorioContexto),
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
