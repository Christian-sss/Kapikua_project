package com.projects.kapikua_api.evaluacion;

import com.projects.kapikua_api.evaluacion.application.port.out.CobrosCliente;
import com.projects.kapikua_api.evaluacion.domain.model.CobrosDelPeriodo;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.projects.kapikua_api.shared.identidad.DatosIdentidad;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import com.projects.kapikua_api.shared.parametros.ParametroError;
import com.projects.kapikua_api.shared.parametros.ParametrosCliente;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * En producción evaluación le pide los datos del usuario a identidad, los cobros a billetera y los parámetros a
 * cumplimiento, todos por REST. Las pruebas de integración no levantan esos servicios: los usuarios, sus consentimientos
 * y sus cobros se guardan en memoria, y los parámetros se leen de la tabla {@code cumplimiento.parametro} que deja
 * {@code database/cumplimiento/V1__base.sql} en la base de prueba. Los adaptadores REST se prueban aparte.
 */
@TestConfiguration
class DoblesDePruebaConfig {
    /** Lo que en producción viviría en otros servicios. */
    static class Otros {
        private final Map<Long, DatosIdentidad> usuarios = new ConcurrentHashMap<>();
        private final Map<Long, Set<TipoConsentimiento>> consentimientos = new ConcurrentHashMap<>();
        private final Set<Long> conHistoria = ConcurrentHashMap.newKeySet();

        /** Usuario nuevo cuyo DNI termina en {@code digito} (la Central de Riesgos simulada responde según ese dígito). */
        UsuarioId usuario(char digito, boolean consiente) {
            var azar = ThreadLocalRandom.current();
            var id = 1_000_000L + azar.nextLong(900_000_000L);
            var dni = String.valueOf(1_000_000 + azar.nextInt(8_999_999)) + digito;
            usuarios.put(id, new DatosIdentidad(new UsuarioId(id), dni, "Ana", "Quispe", "a" + id + "@outlook.com",
                    "****" + dni.substring(4), true, true));
            var vigentes = new HashSet<TipoConsentimiento>();
            if (consiente) vigentes.add(TipoConsentimiento.EVALUACION_CON_BILLETERA);
            consentimientos.put(id, vigentes);
            return new UsuarioId(id);
        }

        /** 12 semanas con 5 cobros de S/ 300 de 15 pagadores distintos y una billetera de 200 días. */
        void conHistoriaDeCobros(UsuarioId u) {
            conHistoria.add(u.valor());
        }

        Optional<CobrosDelPeriodo> cobros(UsuarioId u, int semanas) {
            if (!usuarios.containsKey(u.valor())) return Optional.empty();
            return Optional.of(conHistoria.contains(u.valor())
                    ? new CobrosDelPeriodo(semanas, Dinero.de("18000"), 12, 60, 15, 200)
                    : new CobrosDelPeriodo(semanas, Dinero.CERO, 0, 0, 0, 0));
        }
    }

    @Bean
    Otros otros() {
        return new Otros();
    }

    @Bean
    @Primary
    ClienteIdentidad identidadDePrueba(Otros otros) {
        return new ClienteIdentidad(new ClienteInterno("http://localhost:1", "sin-uso")) {
            @Override
            public Optional<DatosIdentidad> porId(UsuarioId usuarioId) {
                return Optional.ofNullable(otros.usuarios.get(usuarioId.valor()));
            }

            @Override
            public boolean consentimientoVigente(UsuarioId usuarioId, TipoConsentimiento tipo) {
                return otros.consentimientos.getOrDefault(usuarioId.valor(), Set.of()).contains(tipo);
            }
        };
    }

    @Bean
    @Primary
    CobrosCliente cobrosDePrueba(Otros otros) {
        return (usuarioId, fechaSolicitud, semanas) -> otros.cobros(usuarioId, semanas);
    }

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
