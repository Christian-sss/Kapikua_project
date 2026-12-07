package com.projects.kapikua_api.billetera;

import com.projects.kapikua_api.administracion.Periodo;
import com.projects.kapikua_api.administracion.ReportesConsulta;
import com.projects.kapikua_api.billetera.application.port.in.ConciliarUseCase;
import com.projects.kapikua_api.billetera.application.port.in.CuentaDestinoUseCase;
import com.projects.kapikua_api.billetera.application.port.in.DespacharOrdenesUseCase;
import com.projects.kapikua_api.billetera.application.port.in.RecargarUseCase;
import com.projects.kapikua_api.billetera.application.port.in.RetirarUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.infrastructure.adapter.out.canal.CanalRecargaSimulado;
import com.projects.kapikua_api.billetera.infrastructure.adapter.out.canal.CanalRetiroSimulado;
import com.projects.kapikua_api.identidad.dto.RegistroForm;
import com.projects.kapikua_api.identidad.error.RegistroError;
import com.projects.kapikua_api.identidad.service.RegistroService;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CU-19: la conciliación diaria corrige lo que no llegó por notificación y publica cada diferencia como evento
 * (cumplimiento-service la convierte en alerta); un retiro publica su transacción (con ella cumplimiento aplica RN-38);
 * los datos del reporte de conciliación salen de las recargas y retiros.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "kapikua.despachador.habilitado=false")
@RecordApplicationEvents
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class ConciliacionIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    static final String CCI = "00212345678901234567";

    @Autowired RegistroService registrar;
    @Autowired RecargarUseCase recargar;
    @Autowired CuentaDestinoUseCase cuentas;
    @Autowired RetirarUseCase retirar;
    @Autowired DespacharOrdenesUseCase despachador;
    @Autowired ConciliarUseCase conciliacion;
    @Autowired CanalRecargaSimulado red;
    @Autowired CanalRetiroSimulado banco;
    @Autowired ReportesConsulta reportes;
    @Autowired ApplicationEvents eventos;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;

    private UsuarioId registrarCliente() {
        var r = ThreadLocalRandom.current();
        String dni;
        do { dni = String.valueOf(10_000_000 + r.nextInt(89_999_999)); } while (dni.endsWith("666"));
        var celular = "9" + (10_000_000 + r.nextInt(89_999_999));
        var resultado = registrar.registrar(new RegistroForm(dni, LocalDate.of(1990, 1, 1),
                "c" + dni + "@outlook.com", celular, null, "Kapikua2026", true));
        return ((Result.Ok<UsuarioId, RegistroError>) resultado).valor();
    }

    private static <T> T ok(Result<T, ErrorBilletera> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<T, ErrorBilletera>) r).valor();
    }

    private LocalDate hoy() {
        return LocalDate.now(clock);
    }

    private String sufijo() {
        return "-" + hoy().format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    private Dinero saldo(UsuarioId u) {
        return Dinero.de(jdbc.queryForObject("select saldo from billetera.billetera where usuario_id = ?",
                BigDecimal.class, u.valor()));
    }

    private Map<String, Object> fila(String tabla, Long id) {
        return jdbc.queryForMap("select * from billetera." + tabla + " where id = ?", id);
    }

    /** Las diferencias publicadas con esa referencia: cumplimiento-service las guarda como alertas. */
    private List<DiferenciaConciliacion> alertas(String referencia) {
        return eventos.stream(DiferenciaConciliacion.class).filter(d -> referencia.equals(d.referencia())).toList();
    }

    private Long recargaPagadaSinNotificar(UsuarioId u, String monto) {
        var id = ok(recargar.solicitar(u, Dinero.de(monto), UUID.randomUUID().toString()));
        assertThat(red.pagar(recargar.detalle(u, id).orElseThrow().codigoPago())).isPresent();
        return id;
    }

    private Long retiroEnProceso(UsuarioId u, String monto) {
        var referencia = UUID.randomUUID().toString();
        var p = ok(retirar.preparar(u, Dinero.de(monto), referencia));
        var id = ok(retirar.retirar(u, Dinero.de(monto), referencia, p.codigoMostrado()));
        despachador.despachar();
        assertThat(fila("retiro", id).get("estado")).isEqualTo("EN_PROCESO");
        return id;
    }

    private UsuarioId clienteConCuenta() {
        var u = registrarCliente();
        var v = ok(cuentas.verificar(u, CCI));
        assertThat(cuentas.registrar(u, CCI, v.codigoMostrado()).esOk()).isTrue();
        return u;
    }

    @Test
    void elDepositoPagadoSinNotificacionSeAcreditaYQuedaComoDiferencia() {
        var u = registrarCliente();
        var id = recargaPagadaSinNotificar(u, "80");

        var resumen = conciliacion.conciliar(hoy());
        assertThat(resumen.revisadas()).isPositive();
        assertThat(fila("recarga", id).get("estado")).isEqualTo("CONFIRMADA");
        assertThat(saldo(u)).isEqualTo(Dinero.de("80"));
        var diferencia = alertas("REC-" + id + sufijo());
        assertThat(diferencia).isNotEmpty();
        assertThat(diferencia.getFirst().detalle()).contains("sin notificación");

        conciliacion.conciliar(hoy());
        assertThat(saldo(u)).as("no se acredita dos veces").isEqualTo(Dinero.de("80"));

        var operacion = reportes.operacionesExternas(Periodo.de(hoy().toString(), null, hoy())).stream()
                .filter(o -> o.operacion().equals("RECARGA") && o.id().equals(id)).findFirst().orElseThrow();
        assertThat(operacion.estado()).isEqualTo("CONFIRMADA");
        assertThat(operacion.abierta()).isFalse();
        assertThat(operacion.prefijo()).isEqualTo("REC-" + id + "-");
        assertThat(operacion.dni()).startsWith("****");
    }

    @Test
    void laRecargaVencidaSinPagoSeCierraSinDiferencia() {
        var u = registrarCliente();
        var id = ok(recargar.solicitar(u, Dinero.de("30"), UUID.randomUUID().toString()));
        jdbc.update("update billetera.recarga set vence_en = now() - interval '1 minute' where id = ?", id);

        conciliacion.conciliar(hoy());
        assertThat(fila("recarga", id).get("estado")).isEqualTo("VENCIDA");
        assertThat(alertas("REC-" + id + sufijo())).isEmpty();
        assertThat(saldo(u)).isEqualTo(Dinero.de("0"));
    }

    @Test
    void siLaRedNoRespondeLaRecargaSigueVigenteYSeAvisa() {
        var u = registrarCliente();
        var id = ok(recargar.solicitar(u, Dinero.de("30"), UUID.randomUUID().toString()));
        red.simularDisponibilidad(false);
        try {
            assertThat(conciliacion.conciliar(hoy()).pendientes()).isPositive();
        } finally {
            red.simularDisponibilidad(true);
        }
        assertThat(fila("recarga", id).get("estado")).isEqualTo("PENDIENTE");
        assertThat(alertas("REC-" + id + sufijo()).getFirst().detalle()).contains("no respondió");
    }

    @Test
    void elRetiroQueElBancoConfirmoSinNotificarSeCompleta() {
        var u = clienteConCuenta();
        jdbc.update("update billetera.billetera set saldo = 500 where usuario_id = ?", u.valor());
        var id = retiroEnProceso(u, "200");
        banco.resolver((String) fila("retiro", id).get("referencia"), true, null);

        conciliacion.conciliar(hoy());
        assertThat(fila("retiro", id).get("estado")).isEqualTo("COMPLETADO");
        assertThat(saldo(u)).isEqualTo(Dinero.de("300"));
        assertThat(alertas("RET-" + id + sufijo()).getFirst().detalle()).contains("se completó");
    }

    @Test
    void rn37ElRetiroSinConfirmacionEn24HorasSeRevierte() {
        var u = clienteConCuenta();
        jdbc.update("update billetera.billetera set saldo = 500 where usuario_id = ?", u.valor());
        var id = retiroEnProceso(u, "120");
        jdbc.update("update billetera.retiro set fecha = now() - interval '25 hours' where id = ?", id);

        conciliacion.conciliar(hoy());
        assertThat(fila("retiro", id)).containsEntry("estado", "REVERTIDO")
                .containsEntry("motivo", "Sin confirmación del banco en 24 horas");
        assertThat(jdbc.queryForObject("select saldo_transito from billetera.billetera where usuario_id = ?",
                BigDecimal.class, u.valor())).isEqualByComparingTo("0");
        assertThat(saldo(u)).isEqualTo(Dinero.de("500"));
        assertThat(alertas("RET-" + id + sufijo()).getFirst().detalle()).contains("RN-37");
    }

    /** RN-38 se evalúa en cumplimiento-service con este evento; aquí se comprueba que billetera lo publica completo. */
    @Test
    void elRetiroCompletadoPublicaSuTransaccionParaQueCumplimientoEvalueRn38() {
        var u = clienteConCuenta();
        recargaPagadaSinNotificar(u, "100");
        conciliacion.conciliar(hoy());
        assertThat(saldo(u)).isEqualTo(Dinero.de("100"));

        var id = retiroEnProceso(u, "95");
        banco.resolver((String) fila("retiro", id).get("referencia"), true, null);
        conciliacion.conciliar(hoy());

        var tx = (Long) fila("retiro", id).get("transaccion_id");
        var publicadas = eventos.stream(TransaccionRegistrada.class).filter(e -> tx.equals(e.transaccionId())).toList();
        assertThat(publicadas).hasSize(1);
        assertThat(publicadas.getFirst().tipo()).isEqualTo("RETIRO");
        assertThat(publicadas.getFirst().monto()).isEqualTo(Dinero.de("95"));
        assertThat(publicadas.getFirst().billeteraOrigenId()).isNotNull();
        assertThat(publicadas.getFirst().idEvento()).isNotNull();
    }
}
