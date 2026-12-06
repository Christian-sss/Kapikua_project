package com.projects.kapikua_api.billetera;

import com.projects.kapikua_api.billetera.application.port.in.RecargarUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.infrastructure.adapter.in.web.FirmaNotificaciones;
import com.projects.kapikua_api.billetera.infrastructure.adapter.out.canal.CanalRecargaSimulado;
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

/** CU-17 de punta a punta: código de pago, notificación firmada por HTTP, idempotencia y depósito por devolver. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class RecargaIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired RegistroService registrar;
    @Autowired RecargarUseCase recargar;
    @Autowired CanalRecargaSimulado red;
    @Autowired FirmaNotificaciones firma;
    @Autowired JdbcTemplate jdbc;
    @Value("${local.server.port}") int puerto;

    private record Respuesta(int estado, String cuerpo) {}

    private UsuarioId registrarCliente() {
        var r = ThreadLocalRandom.current();
        String dni;
        do { dni = String.valueOf(10_000_000 + r.nextInt(89_999_999)); } while (dni.endsWith("666"));
        var celular = "9" + (10_000_000 + r.nextInt(89_999_999));
        var resultado = registrar.registrar(new RegistroForm(dni, LocalDate.of(1990, 1, 1),
                "r" + dni + "@outlook.com", celular, null, "Kapikua2026", true));
        return ((Result.Ok<UsuarioId, RegistroError>) resultado).valor();
    }

    private static <T> T ok(Result<T, ErrorBilletera> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<T, ErrorBilletera>) r).valor();
    }

    private Dinero saldo(UsuarioId u) {
        return Dinero.de(jdbc.queryForObject("select saldo from billetera.billetera where usuario_id = ?",
                BigDecimal.class, u.valor()));
    }

    private Map<String, Object> recarga(Long id) {
        return jdbc.queryForMap("select * from billetera.recarga where id = ?", id);
    }

    private String cuerpo(Long recargaId, String referenciaProveedor, String monto) {
        var referencia = recarga(recargaId).get("referencia");
        return "{\"referencia\":\"" + referencia + "\",\"referenciaProveedor\":\"" + referenciaProveedor
                + "\",\"monto\":" + monto + "}";
    }

    private Respuesta notificar(String cuerpo, long sello, String firmaEnviada) {
        return RestClient.create().post().uri("http://localhost:" + puerto + "/notificaciones/red-recaudacion")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Timestamp", String.valueOf(sello))
                .header("X-Firma", firmaEnviada)
                .body(cuerpo)
                .exchange((pedido, respuesta) -> new Respuesta(respuesta.getStatusCode().value(),
                        new String(respuesta.getBody().readAllBytes())));
    }

    private Respuesta notificarFirmado(String cuerpo) {
        var sello = Instant.now().getEpochSecond();
        return notificar(cuerpo, sello, firma.firmar("red-recaudacion", sello, cuerpo).orElseThrow());
    }

    @Test
    void elDepositoNotificadoSeAcreditaUnaSolaVez() {
        var ana = registrarCliente();
        assertThat(ok(recargar.maximo(ana))).isEqualTo(Dinero.de("3300"));

        var referencia = UUID.randomUUID().toString();
        var id = ok(recargar.solicitar(ana, Dinero.de("50"), referencia));
        assertThat(ok(recargar.solicitar(ana, Dinero.de("50"), referencia))).as("doble envío").isEqualTo(id);
        var detalle = recargar.detalle(ana, id).orElseThrow();
        assertThat(detalle.pendiente()).isTrue();
        assertThat(detalle.codigoPago()).matches("\\d{10}");

        var cuerpo = cuerpo(id, "RED-" + id, "50.00");
        var primera = notificarFirmado(cuerpo);
        assertThat(primera.estado()).isEqualTo(200);
        assertThat(primera.cuerpo()).contains("ACREDITADA");
        assertThat(saldo(ana)).isEqualTo(Dinero.de("50"));
        assertThat(recarga(id).get("estado")).isEqualTo("CONFIRMADA");
        assertThat(jdbc.queryForObject("select tipo from billetera.transaccion where id = ?", String.class,
                recarga(id).get("transaccion_id"))).isEqualTo("RECARGA");

        var repetida = notificarFirmado(cuerpo);
        assertThat(repetida.estado()).isEqualTo(200);
        assertThat(repetida.cuerpo()).contains("YA_PROCESADA");
        assertThat(saldo(ana)).isEqualTo(Dinero.de("50"));
        assertThat(ok(recargar.maximo(ana))).isEqualTo(Dinero.de("3300"));
    }

    @Test
    void rnf20SeRechazaLaNotificacionSinFirmaValidaOConSelloViejo() {
        var ana = registrarCliente();
        var id = ok(recargar.solicitar(ana, Dinero.de("80"), UUID.randomUUID().toString()));
        var cuerpo = cuerpo(id, "RED-" + id, "80.00");
        var ahora = Instant.now().getEpochSecond();

        assertThat(notificar(cuerpo, ahora, "00".repeat(32)).estado()).isEqualTo(401);
        var otroCuerpo = cuerpo(id, "RED-" + id, "8000.00");
        assertThat(notificar(otroCuerpo, ahora, firma.firmar("red-recaudacion", ahora, cuerpo).orElseThrow()).estado())
                .as("cuerpo alterado").isEqualTo(401);
        var viejo = ahora - 600;
        assertThat(notificar(cuerpo, viejo, firma.firmar("red-recaudacion", viejo, cuerpo).orElseThrow()).estado())
                .as("más de 5 minutos").isEqualTo(401);

        assertThat(saldo(ana)).isEqualTo(Dinero.CERO);
        assertThat(recarga(id).get("estado")).isEqualTo("PENDIENTE");
    }

    @Test
    void unMontoDistintoNoSeAcredita() {
        var ana = registrarCliente();
        var id = ok(recargar.solicitar(ana, Dinero.de("80"), UUID.randomUUID().toString()));
        assertThat(notificarFirmado(cuerpo(id, "RED-" + id, "79.99")).estado()).isEqualTo(422);
        assertThat(saldo(ana)).isEqualTo(Dinero.CERO);
    }

    @Test
    void rn34ElDepositoQueSuperariaElSaldoMaximoQuedaPorDevolver() {
        var ana = registrarCliente();
        var id = ok(recargar.solicitar(ana, Dinero.de("100"), UUID.randomUUID().toString()));
        jdbc.update("update billetera.billetera set saldo = 10400 where usuario_id = ?", ana.valor());

        var respuesta = notificarFirmado(cuerpo(id, "RED-" + id, "100.00"));
        assertThat(respuesta.estado()).isEqualTo(200);
        assertThat(respuesta.cuerpo()).contains("POR_DEVOLVER");
        assertThat(saldo(ana)).isEqualTo(Dinero.de("10400"));
        assertThat(recarga(id)).containsEntry("estado", "VENCIDA").containsEntry("por_devolver", true);
        assertThat(ok(recargar.maximo(ana))).isEqualTo(Dinero.de("50"));
    }

    @Test
    void siLaRedNoRespondeNoSeGeneraElCodigo() {
        var ana = registrarCliente();
        var referencia = UUID.randomUUID().toString();
        red.simularDisponibilidad(false);
        try {
            var r = recargar.solicitar(ana, Dinero.de("20"), referencia);
            assertThat(((Result.Err<Long, ErrorBilletera>) r).error()).isInstanceOf(ErrorBilletera.CanalNoDisponible.class);
        } finally {
            red.simularDisponibilidad(true);
        }
        assertThat(jdbc.queryForObject("select count(*) from billetera.recarga where referencia = ?", Integer.class,
                referencia)).isZero();
    }

    @Test
    void elSimuladorDeLaRedPagaElCodigoYNotificaConFirma() {
        var ana = registrarCliente();
        var id = ok(recargar.solicitar(ana, Dinero.de("35.50"), UUID.randomUUID().toString()));
        var orden = red.pagar(recargar.detalle(ana, id).orElseThrow().codigoPago()).orElseThrow();
        assertThat(red.consultarEstado(orden.referencia()).orElseThrow().pagado()).isTrue();

        var cuerpo = "{\"referencia\":\"" + orden.referencia() + "\",\"referenciaProveedor\":\""
                + orden.referenciaProveedor() + "\",\"monto\":35.50}";
        assertThat(notificarFirmado(cuerpo).estado()).isEqualTo(200);
        assertThat(saldo(ana)).isEqualTo(Dinero.de("35.50"));
    }
}
