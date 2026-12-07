package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.projects.kapikua_api.shared.identidad.DatosIdentidad;
import com.projects.kapikua_api.shared.identidad.ResumenUsuario;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * En producción los usuarios, consentimientos y códigos de un solo uso viven en identidad-service. Las pruebas de
 * integración de billetera no lo levantan: leen y escriben la tabla {@code identidad.usuario} que deja database/identidad/V1__base.sql en
 * la base de prueba y generan los códigos en memoria. La conducta real de identidad se prueba en su propio módulo.
 */
@Configuration
class IdentidadDePruebaConfig {
    private static final String RESUMEN = """
            select id, '****' || right(dni, 4) as dni, nombres || ' ' || apellidos as nombre, fecha_creacion, activo
            from identidad.usuario""";

    @Bean
    @Primary
    ClienteIdentidad identidadDePrueba(JdbcClient jdbc) {
        return new ClienteIdentidad(new ClienteInterno("http://localhost:1", "sin-uso")) {
            @Override
            public Optional<DatosIdentidad> porId(UsuarioId usuarioId) {
                return jdbc.sql("select * from identidad.usuario where id = :id").param("id", usuarioId.valor())
                        .query((rs, n) -> new DatosIdentidad(new UsuarioId(rs.getLong("id")), rs.getString("dni"),
                                rs.getString("nombres"), rs.getString("apellidos"), rs.getString("correo"),
                                "****" + rs.getString("dni").substring(4), rs.getBoolean("identidad_validada"),
                                rs.getBoolean("activo")))
                        .optional();
            }

            @Override
            public boolean consentimientoVigente(UsuarioId usuarioId, TipoConsentimiento tipo) {
                return jdbc.sql("""
                                select count(*) from identidad.consentimiento
                                where usuario_id = :u and tipo = :t and revocado_en is null""")
                        .param("u", usuarioId.valor()).param("t", tipo.name()).query(Long.class).single() > 0;
            }

            @Override
            public boolean otorgarConsentimiento(UsuarioId usuarioId, TipoConsentimiento tipo) {
                if (porId(usuarioId).isEmpty()) return false;
                if (!consentimientoVigente(usuarioId, tipo)) {
                    jdbc.sql("insert into identidad.consentimiento (usuario_id, tipo, version_texto) values (:u, :t, 'v1')")
                            .param("u", usuarioId.valor()).param("t", tipo.name()).update();
                }
                return true;
            }

            @Override
            public boolean garantiaAvalVigente(UsuarioId usuarioId) {
                return consentimientoVigente(usuarioId, TipoConsentimiento.GARANTIA_AVAL);
            }

            @Override
            public List<ResumenUsuario> resumenes(Collection<Long> ids) {
                if (ids.isEmpty()) return List.of();
                return jdbc.sql(RESUMEN + " where id in (:ids)").param("ids", ids).query(IdentidadDePruebaConfig::resumen).list();
            }

            @Override
            public List<ResumenUsuario> clientesRegistrados(OffsetDateTime desde, OffsetDateTime hasta) {
                return jdbc.sql(RESUMEN + " where rol = 'CLIENTE' and fecha_creacion >= :d and fecha_creacion < :h "
                                + "order by fecha_creacion desc")
                        .param("d", desde).param("h", hasta).query(IdentidadDePruebaConfig::resumen).list();
            }
        };
    }

    private static ResumenUsuario resumen(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new ResumenUsuario(rs.getLong("id"), rs.getString("dni"), rs.getString("nombre"),
                rs.getObject("fecha_creacion", OffsetDateTime.class), rs.getBoolean("activo"));
    }

    /** Mismas reglas que el generador real: un código por usuario y propósito, ligado al detalle, 3 intentos. */
    @Bean
    @Primary
    CodigoUnSoloUso codigosDePrueba() {
        return new CodigoUnSoloUso() {
            record Clave(UsuarioId usuarioId, Proposito proposito) {}

            record Entrada(String codigo, String detalle, int[] intentos) {}

            private final Map<Clave, Entrada> vigentes = new ConcurrentHashMap<>();
            private final SecureRandom aleatorio = new SecureRandom();

            @Override
            public String generar(UsuarioId usuarioId, Proposito proposito, String detalleOperacion) {
                var codigo = String.format("%06d", aleatorio.nextInt(1_000_000));
                vigentes.put(new Clave(usuarioId, proposito), new Entrada(codigo, detalleOperacion, new int[1]));
                return codigo;
            }

            @Override
            public Result<Void, CodigoError> validar(UsuarioId usuarioId, Proposito proposito, String detalleOperacion,
                                                     String codigo) {
                var clave = new Clave(usuarioId, proposito);
                var entrada = vigentes.get(clave);
                if (entrada == null) return Result.err(new CodigoError.Vencido());
                if (entrada.codigo().equals(codigo == null ? null : codigo.trim()) && entrada.detalle().equals(detalleOperacion)) {
                    vigentes.remove(clave);
                    return Result.ok();
                }
                if (++entrada.intentos()[0] >= 3) vigentes.remove(clave);
                return Result.err(new CodigoError.Invalido());
            }
        };
    }
}
