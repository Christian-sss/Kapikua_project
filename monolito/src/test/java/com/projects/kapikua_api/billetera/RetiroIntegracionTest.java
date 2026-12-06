package com.projects.kapikua_api.billetera;

import com.projects.kapikua_api.billetera.application.port.in.CuentaDestinoUseCase;
import com.projects.kapikua_api.billetera.application.port.in.DespacharOrdenesUseCase;
import com.projects.kapikua_api.billetera.application.port.in.RetirarUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.infrastructure.adapter.in.web.FirmaNotificaciones;
import com.projects.kapikua_api.billetera.infrastructure.adapter.out.canal.CanalRetiroSimulado;
import com.projects.kapikua_api.identidad.dto.RegistroForm;
import com.projects.kapikua_api.identidad.error.RegistroError;
import com.projects.kapikua_api.identidad.service.RegistroService;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CU-18 de punta a punta: cuenta de destino validada por DNI, fase 1 con tránsito y bandeja, despachador con
 * reintentos y respuesta firmada del banco. El despachador programado se apaga para controlar cuándo corre.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "kapikua.despachador.habilitado=false")
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class RetiroIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    static final String CCI = "00212345678901234567";

    @Autowired RegistroService registrar;
    @Autowired CuentaDestinoUseCase cuentas;
    @Autowired RetirarUseCase retirar;
    @Autowired DespacharOrdenesUseCase despachador;
    @Autowired CanalRetiroSimulado banco;
    @Autowired FirmaNotificaciones firma;
    @Autowired JdbcTemplate jdbc;
    @Value("${local.server.port}") int puerto;

    private UsuarioId registrarCliente() {
        var r = ThreadLocalRandom.current();
        String dni;
        do { dni = String.valueOf(10_000_000 + r.nextInt(89_999_999)); } while (dni.endsWith("666"));
        var celular = "9" + (10_000_000 + r.nextInt(89_999_999));
        var resultado = registrar.registrar(new RegistroForm(dni, LocalDate.of(1990, 1, 1),
                "t" + dni + "@outlook.com", celular, null, "Kapikua2026", true));
        return ((Result.Ok<UsuarioId, RegistroError>) resultado).valor();
    }

    private static <T> T ok(Result<T, ErrorBilletera> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<T, ErrorBilletera>) r).valor();
    }

    private static <T> ErrorBilletera err(Result<T, ErrorBilletera> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<T, ErrorBilletera>) r).error();
    }

    private void fondear(UsuarioId u, String saldo, String apartado) {
        jdbc.update("update billetera.billetera set saldo = ?, saldo_apartado = ? where usuario_id = ?",
                new BigDecimal(saldo), new BigDecimal(apartado), u.valor());
    }

    private Map<String, Object> billetera(UsuarioId u) {
        return jdbc.queryForMap("select saldo, saldo_apartado, saldo_transito from billetera.billetera where usuario_id = ?",
                u.valor());
    }

    private Map<String, Object> retiro(Long id) {
        return jdbc.queryForMap("select * from billetera.retiro where id = ?", id);
    }

    private Map<String, Object> orden(Long retiroId) {
        return jdbc.queryForMap("select * from billetera.bandeja_salida where retiro_id = ?", retiroId);
    }

    private UsuarioId clienteConCuenta(String saldo, String apartado) {
        var u = registrarCliente();
        var v = ok(cuentas.verificar(u, CCI));
        assertThat(cuentas.registrar(u, CCI, v.codigoMostrado()).esOk()).isTrue();
        fondear(u, saldo, apartado);
        return u;
    }

    private Long pedirRetiro(UsuarioId u, String monto) {
        var referencia = UUID.randomUUID().toString();
        var p = ok(retirar.preparar(u, Dinero.de(monto), referencia));
        return ok(retirar.retirar(u, Dinero.de(monto), referencia, p.codigoMostrado()));
    }

    private int notificarBanco(Long retiroId, String estado) {
        var r = retiro(retiroId);
        var cuerpo = "{\"referencia\":\"" + r.get("referencia") + "\",\"referenciaBanco\":\"BCO-" + retiroId
                + "\",\"estado\":\"" + estado + "\",\"motivo\":\"Cuenta cerrada\"}";
        var sello = Instant.now().getEpochSecond();
        return RestClient.create().post().uri("http://localhost:" + puerto + "/notificaciones/banco")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Timestamp", String.valueOf(sello))
                .header("X-Firma", firma.firmar("banco", sello, cuerpo).orElseThrow())
                .body(cuerpo)
                .exchange((pedido, respuesta) -> respuesta.getStatusCode().value());
    }

    @Test
    void rn35LaCuentaDebeSerDelClienteYSeRegistraConCodigo() {
        var u = registrarCliente();
        assertThat(err(cuentas.verificar(u, "00212345678901239999"))).isInstanceOf(ErrorBilletera.TitularDistinto.class);
        assertThat(err(cuentas.verificar(u, "123"))).isInstanceOf(ErrorBilletera.CciInvalido.class);

        var v = ok(cuentas.verificar(u, CCI));
        assertThat(v.banco()).isEqualTo("BCP");
        assertThat(err(cuentas.registrar(u, CCI, "000000".equals(v.codigoMostrado()) ? "111111" : "000000")))
                .isInstanceOf(ErrorBilletera.CodigoNoValido.class);
        assertThat(cuentas.cuenta(u)).isEmpty();

        var otra = ok(cuentas.verificar(u, CCI));
        assertThat(cuentas.registrar(u, CCI, otra.codigoMostrado()).esOk()).isTrue();
        assertThat(cuentas.cuenta(u).orElseThrow().cciEnmascarado()).isEqualTo("•••• 4567");
        assertThat(err(retirar.preparar(registrarCliente(), Dinero.de("1"), "x")))
                .isInstanceOf(ErrorBilletera.SinCuentaDestino.class);
    }

    @Test
    void elRetiroPasaPorTransitoYSeCompletaConLaConfirmacionDelBanco() {
        var u = clienteConCuenta("500", "0");
        assertThat(ok(retirar.maximo(u))).isEqualTo(Dinero.de("500"));
        var referencia = UUID.randomUUID().toString();
        var p = ok(retirar.preparar(u, Dinero.de("200"), referencia));
        var id = ok(retirar.retirar(u, Dinero.de("200"), referencia, p.codigoMostrado()));
        assertThat(ok(retirar.retirar(u, Dinero.de("200"), referencia, "000000"))).as("doble envío").isEqualTo(id);

        assertThat(billetera(u)).containsEntry("saldo", new BigDecimal("500.00"))
                .containsEntry("saldo_transito", new BigDecimal("200.00"));
        assertThat(ok(retirar.maximo(u))).isEqualTo(Dinero.de("300"));
        assertThat(retiro(id).get("estado")).isEqualTo("SOLICITADO");
        assertThat(orden(id).get("estado")).isEqualTo("PENDIENTE");

        despachador.despachar();
        assertThat(retiro(id).get("estado")).isEqualTo("EN_PROCESO");
        assertThat(orden(id).get("estado")).isEqualTo("ENVIADA");

        assertThat(notificarBanco(id, "COMPLETADO")).isEqualTo(200);
        assertThat(retiro(id).get("estado")).isEqualTo("COMPLETADO");
        assertThat(billetera(u)).containsEntry("saldo", new BigDecimal("300.00"))
                .containsEntry("saldo_transito", new BigDecimal("0.00"));
        assertThat(jdbc.queryForObject("select tipo from billetera.transaccion where id = ?", String.class,
                retiro(id).get("transaccion_id"))).isEqualTo("RETIRO");

        assertThat(notificarBanco(id, "COMPLETADO")).as("repetida").isEqualTo(200);
        assertThat(billetera(u)).containsEntry("saldo", new BigDecimal("300.00"));
    }

    @Test
    void rn37SiElBancoRechazaElMontoVuelveAlDisponible() {
        var u = clienteConCuenta("500", "0");
        var id = pedirRetiro(u, "150");
        despachador.despachar();
        assertThat(notificarBanco(id, "RECHAZADO")).isEqualTo(200);
        assertThat(retiro(id)).containsEntry("estado", "REVERTIDO").containsEntry("motivo", "Cuenta cerrada");
        assertThat(billetera(u)).containsEntry("saldo", new BigDecimal("500.00"))
                .containsEntry("saldo_transito", new BigDecimal("0.00"));
        assertThat(notificarBanco(id, "COMPLETADO")).as("ya cerrado").isEqualTo(200);
        assertThat(billetera(u)).containsEntry("saldo", new BigDecimal("500.00"));
    }

    @Test
    void siElBancoRechazaLaOrdenAlRecibirlaSeRevierteEnElActo() {
        var u = clienteConCuenta("500", "0");
        var id = pedirRetiro(u, "100");
        banco.simularRechazoInmediato("CCI inexistente");
        try {
            despachador.despachar();
        } finally {
            banco.simularRechazoInmediato(null);
        }
        assertThat(retiro(id)).containsEntry("estado", "REVERTIDO").containsEntry("motivo", "CCI inexistente");
        assertThat(orden(id).get("estado")).isEqualTo("FALLIDA");
        assertThat(billetera(u)).containsEntry("saldo_transito", new BigDecimal("0.00"));
    }

    @Test
    void siElBancoNoRespondeElDespachadorReintentaConEsperaCreciente() {
        var u = clienteConCuenta("500", "0");
        var id = pedirRetiro(u, "100");
        banco.simularDisponibilidad(false);
        try {
            despachador.despachar();
        } finally {
            banco.simularDisponibilidad(true);
        }
        var orden = orden(id);
        assertThat(orden).containsEntry("estado", "PENDIENTE").containsEntry("intentos", 1);
        assertThat(retiro(id).get("estado")).isEqualTo("SOLICITADO");

        despachador.despachar();
        assertThat(retiro(id).get("estado")).as("todavía espera").isEqualTo("SOLICITADO");

        jdbc.update("update billetera.bandeja_salida set proximo_intento = now() where retiro_id = ?", id);
        despachador.despachar();
        assertThat(retiro(id).get("estado")).isEqualTo("EN_PROCESO");
    }

    @Test
    void rn36NoSeRetiraLoApartadoNiDesdeUnaBilleteraRetenida() {
        var u = clienteConCuenta("100", "60");
        assertThat(ok(retirar.maximo(u))).isEqualTo(Dinero.de("40"));
        assertThat(err(retirar.preparar(u, Dinero.de("40.01"), UUID.randomUUID().toString())))
                .isInstanceOf(ErrorBilletera.SaldoInsuficiente.class);

        jdbc.update("update billetera.billetera set estado = 'RETENIDA', motivo_bloqueo = 'Orden judicial' where usuario_id = ?",
                u.valor());
        assertThat(err(retirar.maximo(u))).isInstanceOf(ErrorBilletera.BilleteraRetenida.class);
        assertThat(err(retirar.preparar(u, Dinero.de("10"), UUID.randomUUID().toString())))
                .isInstanceOf(ErrorBilletera.BilleteraRetenida.class);
    }
}
