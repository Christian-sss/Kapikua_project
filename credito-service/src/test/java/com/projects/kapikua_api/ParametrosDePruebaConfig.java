package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.parametros.ParametroError;
import com.projects.kapikua_api.shared.parametros.ParametrosCliente;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * En producción los parámetros vienen de cumplimiento-service por REST. Las pruebas de integración de credito-service no
 * levantan ese servicio: leen los mismos parámetros de la tabla que deja el script base en la base de prueba.
 */
@Configuration
class ParametrosDePruebaConfig {
    @Bean
    @Primary
    ParametrosCliente parametrosDePrueba(JdbcClient jdbc, Clock clock) {
        return new ParametrosCliente(new ClienteInterno("http://localhost:1", "sin-uso"), clock) {
            @Override
            public Map<String, BigDecimal> vigentes(LocalDate fecha) {
                var tabla = new HashMap<String, BigDecimal>();
                jdbc.sql("""
                                SELECT codigo, valor FROM cumplimiento.parametro
                                WHERE vigente_desde <= :f AND (vigente_hasta IS NULL OR vigente_hasta >= :f)""")
                        .param("f", fecha)
                        .query((rs, n) -> tabla.put(rs.getString("codigo"), rs.getBigDecimal("valor"))).list();
                return tabla;
            }

            @Override
            public Result<BigDecimal, ParametroError> valorVigente(String codigo, LocalDate fecha) {
                var valor = vigentes(fecha).get(codigo);
                return valor == null ? Result.err(new ParametroError.NoVigente(codigo, fecha)) : Result.ok(valor);
            }
        };
    }
}
