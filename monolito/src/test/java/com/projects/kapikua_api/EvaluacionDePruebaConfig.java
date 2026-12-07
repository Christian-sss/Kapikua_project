package com.projects.kapikua_api;

import com.projects.kapikua_api.administracion.NivelesClientes;
import com.projects.kapikua_api.credito.client.EvaluacionCrediticia;
import com.projects.kapikua_api.credito.dto.CondicionesSugeridas;
import com.projects.kapikua_api.credito.dto.Destino;
import com.projects.kapikua_api.credito.dto.NivelCliente;
import com.projects.kapikua_api.credito.dto.ResultadoEvaluacion;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.MatematicaFinanciera;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.parametros.ParametrosCliente;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * En producción la evaluación crediticia vive en evaluacion-service y créditos le habla por REST. Las pruebas de
 * integración del monolito no lo levantan: este doble aplica la política de forma simplificada sobre los datos de la
 * base de prueba (cobros de billetera, historial en {@code evaluacion.historial_crediticio} y parámetros). El score, la
 * Central de Riesgos y la escalera real se prueban en el módulo evaluacion-service.
 *
 * <p>Central de Riesgos simulada, por el último dígito del DNI: 4 a 6 clasificación normal (pueden ser aval),
 * 8 deficiente y 9 pérdida (no aptos); los demás, sin historial.
 */
@Configuration
class EvaluacionDePruebaConfig {
    @Bean
    @Primary
    EvaluacionCrediticia evaluacionDePrueba(JdbcClient jdbc, ParametrosCliente parametros, Clock clock) {
        return new EvaluacionDePrueba(jdbc, parametros, clock);
    }

    @Bean
    @Primary
    NivelesClientes nivelesDePrueba(JdbcClient jdbc) {
        return usuarioIds -> usuarioIds.isEmpty() ? Map.of() : jdbc
                .sql("select usuario_id, nivel from evaluacion.historial_crediticio where usuario_id in (:ids)")
                .param("ids", usuarioIds)
                .query((rs, n) -> Map.entry(rs.getLong("usuario_id"), rs.getInt("nivel"))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    static class EvaluacionDePrueba implements EvaluacionCrediticia {
        private final JdbcClient jdbc;
        private final ParametrosCliente parametros;
        private final Clock clock;
        private final Map<Long, ResultadoEvaluacion> guardadas = new ConcurrentHashMap<>();
        private final AtomicLong ids = new AtomicLong(System.currentTimeMillis());

        EvaluacionDePrueba(JdbcClient jdbc, ParametrosCliente parametros, Clock clock) {
            this.jdbc = jdbc;
            this.parametros = parametros;
            this.clock = clock;
        }

        @Override
        public Result<ResultadoEvaluacion, ErrorCredito> evaluar(UsuarioId usuarioId, Dinero monto, int cuotas, Destino destino) {
            var p = parametros.vigentes(LocalDate.now(clock));
            var nivel = nivelDe(usuarioId, p);
            var faltante = usoMinimoFaltante(usuarioId, nivel, p);
            if (faltante != null) {
                return Result.err(new ErrorCredito.NoSePudoEvaluar("Todavía no puedes solicitar un crédito: " + faltante + "."));
            }
            var minimo = entero(p, "CUOTAS_MIN");
            var maximo = entero(p, "NIVEL_" + nivel + "_MAX_CUOTAS");
            if (cuotas < minimo || cuotas > maximo) {
                return Result.err(new ErrorCredito.NoSePudoEvaluar(
                        "En tu nivel puedes elegir de " + minimo + " a " + maximo + " cuotas semanales."));
            }
            var id = ids.incrementAndGet();
            var ahora = OffsetDateTime.now(clock);
            var clasificacion = clasificacion(usuarioId);
            if ("8".equals(clasificacion) || "9".equals(clasificacion)) {
                var motivo = "Tu clasificación en la Central de Riesgos es " + ("8".equals(clasificacion) ? "DEFICIENTE" : "PERDIDA") + ".";
                var r = new ResultadoEvaluacion(id, usuarioId, "NO_APTO", null, CondicionesSugeridas.ninguna(),
                        Optional.empty(), motivo, ahora);
                guardadas.put(id, r);
                return Result.ok(r);
            }

            var tea = p.get("NIVEL_" + nivel + "_TEA");
            var tasa = MatematicaFinanciera.tasaSemanal(tea);
            var conAvalMaximo = montoMaximo(usuarioId, nivel, p, tasa, cuotas);
            var admiteAval = nivel <= entero(p, "NIVEL_MAX_CON_AVAL");
            var sinAvalMaximo = nivel == 0 ? Dinero.de(p.get("NIVEL_0_TOPE_SIN_AVAL"))
                    : admiteAval
                    ? conAvalMaximo.multiplicar(p.getOrDefault("PORC_SIN_AVAL", BigDecimal.valueOf(100)).movePointLeft(2))
                    : conAvalMaximo;
            var sugerido = menor(monto, sinAvalMaximo);
            var ajustado = sugerido.menorQue(monto);
            var condiciones = new CondicionesSugeridas(sugerido, cuotas, tea,
                    MatematicaFinanciera.cuota(sugerido, tasa, cuotas), entero(p, "RETENCION_MIN"));
            var conAval = admiteAval ? Optional.of(menor(monto, conAvalMaximo)) : Optional.<Dinero>empty();
            var r = new ResultadoEvaluacion(id, usuarioId, ajustado ? "APTO_CON_AJUSTE" : "APTO", 700, condiciones, conAval,
                    ajustado ? "Ajustamos el monto a tu capacidad de pago." : null, ahora);
            guardadas.put(id, r);
            return Result.ok(r);
        }

        @Override
        public Result<Void, ErrorCredito> evaluarAval(UsuarioId avalId) {
            var d = clasificacion(avalId);
            return d != null && Set4a6.contains(d) ? Result.ok() : Result.err(new ErrorCredito.AvalNoCalifica());
        }

        @Override
        public Optional<ResultadoEvaluacion> evaluacion(Long evaluacionId) {
            return Optional.ofNullable(guardadas.get(evaluacionId));
        }

        @Override
        public Result<NivelCliente, ErrorCredito> nivel(UsuarioId usuarioId) {
            var p = parametros.vigentes(LocalDate.now(clock));
            var n = nivelDe(usuarioId, p);
            return Result.ok(new NivelCliente(n, 4, p.get("NIVEL_" + n + "_PORC_CAPACIDAD"), entero(p, "CUOTAS_MIN"),
                    entero(p, "NIVEL_" + n + "_MAX_CUOTAS"), p.get("NIVEL_" + n + "_TEA"), 0,
                    entero(p, "NIVEL_" + n + "_CREDITOS_PARA_SUBIR"), n <= entero(p, "NIVEL_MAX_CON_AVAL"), false,
                    null, null, List.of()));
        }

        private static final List<String> Set4a6 = List.of("4", "5", "6");

        /** Último dígito del DNI, que decide lo que responde la Central de Riesgos simulada. */
        private String clasificacion(UsuarioId usuarioId) {
            return jdbc.sql("select right(dni, 1) from identidad.usuario where id = :u").param("u", usuarioId.valor())
                    .query(String.class).optional().orElse(null);
        }

        /** Con historial, el nivel guardado; sin historial, el 1 si ya cumple el uso mínimo del nivel 1 (RN-08) y si no el 0. */
        private int nivelDe(UsuarioId usuarioId, Map<String, BigDecimal> p) {
            return jdbc.sql("select nivel from evaluacion.historial_crediticio where usuario_id = :u")
                    .param("u", usuarioId.valor()).query(Integer.class).optional()
                    .orElseGet(() -> usoMinimoFaltante(usuarioId, 1, p) == null ? 1 : 0);
        }

        private String usoMinimoFaltante(UsuarioId usuarioId, int nivel, Map<String, BigDecimal> p) {
            var prefijo = nivel == 0 ? "NIVEL_0_USO_MIN_" : "USO_MIN_";
            var dias = entero(p, prefijo + "DIAS");
            var semanas = entero(p, prefijo + "SEMANAS_COBRO");
            var cobros = entero(p, prefijo + "COBROS");
            var periodo = entero(p, "PERIODO_COBROS_SEMANAS");
            var hoy = LocalDate.now(clock);
            var fila = jdbc.sql("""
                    select (cast(:hoy as date) - b.fecha_apertura::date) as dias,
                           count(m.id) as cobros,
                           count(distinct date_trunc('week', m.fecha)) as semanas
                    from billetera.billetera b
                    left join billetera.movimiento m on m.billetera_id = b.id and m.monto > 0
                         and m.fecha >= cast(:desde as date)
                    where b.usuario_id = :u group by b.id""")
                    .param("hoy", hoy).param("desde", hoy.minusWeeks(periodo)).param("u", usuarioId.valor())
                    .query((rs, n) -> new long[]{rs.getLong("dias"), rs.getLong("cobros"), rs.getLong("semanas")})
                    .optional().orElse(new long[]{0, 0, 0});
            if (fila[0] < dias) return "usa tu billetera al menos " + dias + " días";
            if (fila[2] < semanas) return "recibe cobros en al menos " + semanas + " semanas";
            if (fila[1] < cobros) return "recibe al menos " + cobros + " cobros";
            return null;
        }

        /**
         * Mayor monto cuya cuota semanal cabe en la capacidad de pago (el porcentaje del nivel del 30 % del cobro semanal
         * promedio), con el tope por operación y, en el nivel 0, el tope fijo con aval.
         */
        private Dinero montoMaximo(UsuarioId usuarioId, int nivel, Map<String, BigDecimal> p, BigDecimal tasa, int cuotas) {
            var periodo = entero(p, "PERIODO_COBROS_SEMANAS");
            var hoy = LocalDate.now(clock);
            var cobrado = jdbc.sql("""
                    select coalesce(sum(m.monto), 0) from billetera.billetera b
                    join billetera.movimiento m on m.billetera_id = b.id and m.monto > 0 and m.fecha >= cast(:desde as date)
                    where b.usuario_id = :u""").param("desde", hoy.minusWeeks(periodo)).param("u", usuarioId.valor())
                    .query(BigDecimal.class).single();
            var cuotaMaxima = cobrado.divide(BigDecimal.valueOf(periodo), 2, RoundingMode.HALF_EVEN)
                    .multiply(p.get("PORC_CAPACIDAD_PAGO")).movePointLeft(2)
                    .multiply(p.get("NIVEL_" + nivel + "_PORC_CAPACIDAD")).movePointLeft(2);
            var factor = BigDecimal.ONE.subtract(BigDecimal.ONE.add(tasa).pow(-cuotas, new java.math.MathContext(12)))
                    .divide(tasa, 10, RoundingMode.HALF_EVEN);
            var tope = p.get("UIT").multiply(p.get("TOPE_OPERACION_UIT"));
            var maximo = cuotaMaxima.multiply(factor).min(tope);
            return Dinero.de(nivel == 0 ? maximo.min(p.get("NIVEL_0_TOPE_CON_AVAL")) : maximo);
        }

        private static Dinero menor(Dinero a, Dinero b) {
            return a.menorQue(b) ? a : b;
        }

        private static int entero(Map<String, BigDecimal> p, String codigo) {
            var valor = p.get(codigo);
            if (valor == null) throw new IllegalStateException(codigo);
            return valor.intValueExact();
        }
    }
}
