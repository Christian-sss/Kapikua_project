package com.projects.kapikua_api.administracion;

import com.projects.kapikua_api.UsuariosDePrueba;
import com.projects.kapikua_api.billetera.application.service.EnvioService;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class ReportesIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired UsuariosDePrueba usuarios;
    @Autowired EnvioService enviar;
    @Autowired ReportesConsulta reportes;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    Periodo mes;

    record Cliente(UsuarioId id, String dni, String celular) {}

    @BeforeEach
    void preparar() {
        mes = Periodo.de(null, null, LocalDate.now(clock));
    }

    private Cliente cliente() {
        var r = ThreadLocalRandom.current();
        var dni = String.valueOf(10_000_000 + r.nextInt(89_999_999));
        var celular = "9" + (10_000_000 + r.nextInt(89_999_999));
        return new Cliente(usuarios.registrar(dni, "r" + dni + "@outlook.com", celular, "Negocio " + dni), dni, celular);
    }

    private void fondear(UsuarioId usuario, String monto) {
        assertThat(jdbc.update("update billetera.billetera set saldo = saldo + ? where usuario_id = ?",
                new java.math.BigDecimal(monto), usuario.valor())).isEqualTo(1);
    }

    private static String enmascarado(Cliente c) {
        return "****" + c.dni().substring(4);
    }

    @Test
    void elReporteDeClientesEnmascaraElDniYFiltraPorEstadoDeBilletera() {
        var ana = cliente();
        var r = reportes.clientes(mes, null);
        assertThat(r.vacio()).isFalse();
        assertThat(r.filas()).allSatisfy(f -> assertThat(f.dni()).matches("\\*{4}\\d{4}"));
        var fila = r.filas().stream().filter(f -> f.dni().equals(enmascarado(ana))).findFirst().orElseThrow();
        assertThat(fila.celular()).contains("***").doesNotContain(ana.celular());
        assertThat(fila.estadoBilletera()).isEqualTo("ACTIVA");
        assertThat(r.indicadores()).extracting(ReportesConsulta.Indicador::etiqueta).contains("Clientes registrados");
        assertThat(r.graficos()).hasSize(2);
        assertThat(r.graficos().getFirst().barras()).hasSize(mes.desde().lengthOfMonth());

        jdbc.update("update billetera.billetera set estado = 'BLOQUEADA', motivo_bloqueo = 'prueba', version = version + 1 where usuario_id = ?",
                ana.id().valor());
        assertThat(reportes.clientes(mes, "BLOQUEADA").filas()).extracting(ReportesConsulta.FilaCliente::dni).contains(enmascarado(ana));
        assertThat(reportes.clientes(mes, "ACTIVA").filas()).extracting(ReportesConsulta.FilaCliente::dni).doesNotContain(enmascarado(ana));
    }

    @Test
    void elReporteDeTransaccionesMuestraOrigenYDestinoEnmascarados() {
        var ana = cliente();
        var luis = cliente();
        fondear(ana.id(), "200");
        assertThat(enviar.pagarNegocio(ana.id(), luis.celular(), Dinero.de("50"), UUID.randomUUID().toString()).esOk()).isTrue();

        var pagos = reportes.transacciones(mes, "PAGO_NEGOCIO");
        assertThat(pagos.filas()).allSatisfy(f -> assertThat(f.tipo()).isEqualTo("PAGO_NEGOCIO"));
        assertThat(pagos.filas()).anySatisfy(f -> {
            assertThat(f.origen()).isEqualTo("DNI " + enmascarado(ana));
            assertThat(f.destino()).isEqualTo("DNI " + enmascarado(luis));
            assertThat(f.monto()).isEqualTo(Dinero.de("50"));
        });
        var unaFila = reportes.transacciones(mes, null, 1);
        assertThat(unaFila.filas()).hasSize(1);
        assertThat(unaFila.truncado()).isTrue();
        assertThat(unaFila.indicadores()).isEqualTo(reportes.transacciones(mes, null).indicadores());
        assertThat(pagos.filas()).allSatisfy(f -> assertThat(f.fecha().getOffset()).isEqualTo(java.time.ZoneOffset.ofHours(-5)));
        assertThat(reportes.clientes(mes, null).filas())
                .allSatisfy(f -> assertThat(f.registro().getOffset()).isEqualTo(java.time.ZoneOffset.ofHours(-5)));
    }

    @Test
    void sinDatosElReporteQuedaVacioYUnaFechaInvalidaUsaElMesEnCurso() {
        var futuro = Periodo.de(LocalDate.now(clock).plusYears(5).toString(), null, LocalDate.now(clock));
        assertThat(reportes.transacciones(futuro, null).vacio()).isTrue();
        assertThat(reportes.operacionesExternas(futuro)).isEmpty();

        var invalido = Periodo.de(null, "2026-13", LocalDate.now(clock));
        assertThat(invalido.aviso()).isNotNull();
        assertThat(invalido.desde()).isEqualTo(mes.desde());
    }
}
