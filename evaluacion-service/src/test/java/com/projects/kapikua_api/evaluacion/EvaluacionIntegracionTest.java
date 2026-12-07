package com.projects.kapikua_api.evaluacion;

import com.projects.kapikua_api.evaluacion.application.port.in.ActualizarHistorialUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.ConsultarEvaluacionUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.ConsultarEvaluacionUseCase.NivelCliente;
import com.projects.kapikua_api.evaluacion.application.port.in.EvaluarSolicitudUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.ResultadoEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.error.ErrorEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.model.Destino;
import com.projects.kapikua_api.evaluacion.domain.model.SolicitudCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Necesita una base con {@code database/evaluacion/V1__base.sql} y {@code database/cumplimiento/V1__base.sql} (de este
 * último solo se leen los parámetros). Usuarios, consentimientos y cobros son dobles en memoria.
 */
@SpringBootTest
@Import(DoblesDePruebaConfig.class)
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class EvaluacionIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired DoblesDePruebaConfig.Otros otros;
    @Autowired EvaluarSolicitudUseCase evaluar;
    @Autowired ConsultarEvaluacionUseCase consultar;
    @Autowired ActualizarHistorialUseCase historial;
    @Autowired TransactionTemplate transaccion;
    @Autowired JdbcTemplate jdbc;

    private UsuarioId cliente(char digito, boolean conConsentimiento) {
        return otros.usuario(digito, conConsentimiento);
    }

    private void conHistoriaDeCobros(UsuarioId cliente) {
        otros.conHistoriaDeCobros(cliente);
    }

    private static SolicitudCredito solicitud(String monto, int cuotas) {
        return new SolicitudCredito(Dinero.de(monto), cuotas, Destino.CAPITAL_TRABAJO);
    }

    private static ResultadoEvaluacion ok(Result<ResultadoEvaluacion, ErrorEvaluacion> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<ResultadoEvaluacion, ErrorEvaluacion>) r).valor();
    }

    private static ErrorEvaluacion err(Result<?, ErrorEvaluacion> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<?, ErrorEvaluacion>) r).error();
    }

    private int evaluacionesDe(UsuarioId u) {
        return jdbc.queryForObject("select count(*) from evaluacion.evaluacion where usuario_id = ?", Integer.class, u.valor());
    }

    @Test
    void sinConsentimientoNoSeEvalua() {
        var u = cliente('0', false);
        conHistoriaDeCobros(u);
        assertThat(err(evaluar.evaluar(u, solicitud("1000", 8)))).isInstanceOf(ErrorEvaluacion.ConsentimientoFaltante.class);
        assertThat(evaluacionesDe(u)).isZero();
    }

    @Test
    void unaBilleteraNuevaNoCumpleElUsoMinimoYNoSeGuardaEvaluacion() {
        var u = cliente('0', true);
        var e = err(evaluar.evaluar(u, solicitud("1000", 8)));
        assertThat(e).isInstanceOf(ErrorEvaluacion.BilleteraSinUsoMinimo.class);
        assertThat(evaluacionesDe(u)).isZero();
    }

    @Test
    void anaRecibeUnaRecomendacionConAjusteQueQuedaGuardada() {
        var u = cliente('0', true);
        conHistoriaDeCobros(u);
        var inicio = System.nanoTime();
        var r = ok(evaluar.evaluar(u, solicitud("3000", 8)));
        var milisegundos = (System.nanoTime() - inicio) / 1_000_000;

        assertThat(milisegundos).isLessThan(3000);
        assertThat(r.recomendacion()).isEqualTo("APTO_CON_AJUSTE");
        assertThat(r.condiciones().monto().valor()).isCloseTo(new BigDecimal("425"), within(new BigDecimal("3")));
        assertThat(r.montoConAval().orElseThrow().valor()).isCloseTo(new BigDecimal("850"), within(new BigDecimal("3")));
        assertThat(r.condiciones().tea()).isEqualByComparingTo("95");

        var guardada = consultar.porId(r.evaluacionId()).orElseThrow();
        assertThat(guardada).usingRecursiveComparison().ignoringFields("fecha").isEqualTo(r);
        assertThat(guardada.fecha().toInstant()).isEqualTo(r.fecha().toInstant());
        assertThat(jdbc.queryForObject("select jsonb_array_length(factores) from evaluacion.evaluacion where id = ?",
                Integer.class, r.evaluacionId())).isEqualTo(6);
    }

    @Test
    void clasificacionDeficienteQuedaComoNoAptoSinScore() {
        var u = cliente('8', true);
        conHistoriaDeCobros(u);
        var r = ok(evaluar.evaluar(u, solicitud("1000", 8)));
        assertThat(r.recomendacion()).isEqualTo("NO_APTO");
        assertThat(r.score()).isNull();
        assertThat(r.esApta()).isFalse();
        assertThat(consultar.porId(r.evaluacionId()).orElseThrow().condiciones().hayOferta()).isFalse();
        assertThat(r.motivo()).contains("DEFICIENTE");
        assertThat(evaluacionesDe(u)).isEqualTo(1);
    }

    @Test
    void clasificacionCppRecibeUnAjuste() {
        var u = cliente('7', true);
        conHistoriaDeCobros(u);
        var r = ok(evaluar.evaluar(u, solicitud("1000", 8)));
        assertThat(r.recomendacion()).isEqualTo("APTO_CON_AJUSTE");
        assertThat(r.condiciones().monto().valor()).isLessThanOrEqualTo(new BigDecimal("600"));
    }

    @Test
    void elAvalNecesitaClasificacionNormal() {
        assertThat(evaluar.evaluarAval(cliente('5', false))).isInstanceOf(Result.Ok.class);
        assertThat(err(evaluar.evaluarAval(cliente('0', false)))).isInstanceOf(ErrorEvaluacion.AvalClasificacionNoNormal.class);
        assertThat(err(evaluar.evaluarAval(cliente('7', false)))).isInstanceOf(ErrorEvaluacion.AvalClasificacionNoNormal.class);
    }

    @Test
    void unCreditoPagadoATiempoSubeDeNivelYCambiaLasCondiciones() {
        var u = cliente('0', true);
        conHistoriaDeCobros(u);
        // RN-08: ya cumple el uso del nivel 1, así que su primer crédito fue en el nivel 1.
        jdbc.update("insert into evaluacion.historial_crediticio (usuario_id, nivel) values (?, 1)", u.valor());
        transaccion.executeWithoutResult(s -> {
            historial.registrarDesembolso(u);
            historial.registrarAtraso(u, 3);
            historial.registrarCreditoPagado(u, false);
        });

        var nivel = ((Result.Ok<NivelCliente, ErrorEvaluacion>) consultar.nivel(u)).valor();
        assertThat(nivel.nivel()).isEqualTo(2);
        assertThat(nivel.maxCuotas()).isEqualTo(12);
        assertThat(nivel.usoMinimo().cumple()).isTrue();
        assertThat(nivel.usoMinimo().promedioSemanal()).isEqualTo(Dinero.de("1500"));

        var r = ok(evaluar.evaluar(u, solicitud("3000", 12)));
        assertThat(r.condiciones().tea()).isEqualByComparingTo("90");
        // Nivel 2: sin aval se aplica la mitad del porcentaje del nivel (RN-13).
        assertThat(r.condiciones().monto().valor()).isGreaterThan(new BigDecimal("1000"));
        assertThat(r.montoConAval().orElseThrow().valor()).isGreaterThan(new BigDecimal("2000"));
    }

    @Test
    void siPagaElAvalElClienteQuedaBloqueadoYEsNoApto() {
        var u = cliente('0', true);
        conHistoriaDeCobros(u);
        // RN-08: ya cumple el uso del nivel 1, así que su primer crédito fue en el nivel 1.
        jdbc.update("insert into evaluacion.historial_crediticio (usuario_id, nivel) values (?, 1)", u.valor());
        transaccion.executeWithoutResult(s -> {
            historial.registrarDesembolso(u);
            historial.registrarAtraso(u, 16);
            historial.registrarCreditoPagado(u, true);
        });
        // El atraso de 16 días lo bajó al nivel 0, que admite hasta 4 cuotas.
        var r = ok(evaluar.evaluar(u, solicitud("500", 4)));
        assertThat(r.recomendacion()).isEqualTo("NO_APTO");
        assertThat(r.motivo()).contains("bloqueo interno");
        assertThat(err(evaluar.evaluarAval(u))).isInstanceOf(ErrorEvaluacion.AvalClasificacionNoNormal.class);
    }

    @Test
    void lasCuotasDependenDelNivel() {
        var u = cliente('0', true);
        conHistoriaDeCobros(u);
        assertThat(err(evaluar.evaluar(u, solicitud("1000", 12))))
                .isEqualTo(new ErrorEvaluacion.CuotasFueraDeRango(4, 8));
    }
}
