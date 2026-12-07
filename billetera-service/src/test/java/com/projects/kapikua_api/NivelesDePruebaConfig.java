package com.projects.kapikua_api;

import com.projects.kapikua_api.administracion.NivelesClientes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.Map;

/**
 * En producción el nivel crediticio lo da evaluacion-service ({@code GET /internal/clientes/niveles}). Las pruebas
 * de integración de billetera no lo levantan: ningún cliente tiene historial todavía (el reporte lo cuenta como nivel 1).
 */
@Configuration
class NivelesDePruebaConfig {
    @Bean
    @Primary
    NivelesClientes nivelesDePrueba() {
        return ids -> Map.of();
    }
}
