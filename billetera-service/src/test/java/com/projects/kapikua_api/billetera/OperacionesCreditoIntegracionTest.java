package com.projects.kapikua_api.billetera;

import com.projects.kapikua_api.UsuariosDePrueba;
import com.projects.kapikua_api.billetera.application.service.EnvioService;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import com.projects.kapikua_api.shared.evento.CobroRecibido;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La API interna que usa créditos (fase 6), por HTTP y con el token interno: cada operación es idempotente por la
 * referencia (la misma referencia dos veces, o a la vez, deja un solo movimiento) y la retención activa se aparta en
 * la misma transacción del cobro, que publica CobroRecibido con lo apartado (CU-06).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@RecordApplicationEvents
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class OperacionesCreditoIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    record Abono(Long transaccionId) {}

    record Cargo(Long transaccionId, BigDecimal cobrado, BigDecimal deApartado, boolean nuevo) {}

    record Monto(BigDecimal monto) {}

    @Autowired UsuariosDePrueba usuarios;
    @Autowired EnvioService enviar;
    @Autowired ApplicationEvents eventos;
    @Autowired JdbcTemplate jdbc;
    @Value("${local.server.port}") int puerto;
    @Value("${kapikua.interno.token}") String token;
    ClienteInterno api;

    @BeforeEach
    void preparar() {
        api = new ClienteInterno("http://localhost:" + puerto, token, Duration.ofSeconds(10));
    }

    private record Cliente(UsuarioId id, String celular) {}

    private Cliente cliente(String negocio) {
        var r = ThreadLocalRandom.current();
        var dni = String.valueOf(10_000_000 + r.nextInt(89_999_999));
        var celular = "9" + (10_000_000 + r.nextInt(89_999_999));
        return new Cliente(usuarios.registrar(dni, "i" + dni + "@outlook.com", celular, negocio), celular);
    }

    private void fondear(Cliente c, String monto) {
        assertThat(jdbc.update("update billetera.billetera set saldo = saldo + ? where usuario_id = ?",
                new BigDecimal(monto), c.id().valor())).isEqualTo(1);
    }

    private BigDecimal columna(Cliente c, String columna) {
        return jdbc.queryForObject("select " + columna + " from billetera.billetera where usuario_id = ?",
                BigDecimal.class, c.id().valor());
    }

    private int movimientos(Cliente c) {
        return jdbc.queryForObject("""
                select count(*) from billetera.movimiento m join billetera.billetera b on b.id = m.billetera_id
                where b.usuario_id = ?""", Integer.class, c.id().valor());
    }

    private int transacciones(String referencia) {
        return jdbc.queryForObject("select count(*) from billetera.transaccion where referencia = ?", Integer.class, referencia);
    }

    private static <T> T ok(Result<T, ErrorInterno> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<T, ErrorInterno>) r).valor();
    }

    private static ErrorInterno err(Result<?, ErrorInterno> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<?, ErrorInterno>) r).error();
    }

    private Map<String, Object> desembolso(Cliente c, String monto, String referencia) {
        return Map.of("usuarioId", c.id().valor(), "monto", monto, "referencia", referencia, "descripcion", "Desembolso");
    }

    private Map<String, Object> cargo(Cliente c, String monto, String referencia) {
        return Map.of("usuarioId", c.id().valor(), "monto", monto, "usarApartado", "0", "exigirTodo", true,
                "anticipado", false, "referencia", referencia, "descripcion", "Cuota 1");
    }

    @Test
    void elMismoDesembolsoDosVecesAbonaUnaSolaVez() {
        var ana = cliente(null);
        var referencia = "DES-" + UUID.randomUUID();

        var primero = ok(api.post("/internal/desembolsos", desembolso(ana, "800", referencia), Abono.class));
        var segundo = ok(api.post("/internal/desembolsos", desembolso(ana, "800", referencia), Abono.class));

        assertThat(segundo.transaccionId()).isEqualTo(primero.transaccionId());
        assertThat(columna(ana, "saldo")).isEqualByComparingTo("800");
        assertThat(transacciones(referencia)).isEqualTo(1);
        assertThat(movimientos(ana)).isEqualTo(1);
    }

    @Test
    void elMismoCargoDosVecesCobraUnaSolaVezYElSegundoNoEsNuevo() {
        var ana = cliente(null);
        fondear(ana, "100");
        var referencia = "CUO-" + UUID.randomUUID();

        var primero = ok(api.post("/internal/cargos", cargo(ana, "30", referencia), Cargo.class));
        var segundo = ok(api.post("/internal/cargos", cargo(ana, "30", referencia), Cargo.class));

        assertThat(primero.nuevo()).isTrue();
        assertThat(primero.cobrado()).isEqualByComparingTo("30");
        assertThat(segundo.nuevo()).isFalse();
        assertThat(segundo.transaccionId()).isEqualTo(primero.transaccionId());
        assertThat(columna(ana, "saldo")).isEqualByComparingTo("70");
        assertThat(movimientos(ana)).isEqualTo(1);
    }

    @Test
    void elMismoCargoALaVezTambienDejaUnSoloMovimiento() {
        var ana = cliente(null);
        fondear(ana, "100");
        var referencia = "CUO-" + UUID.randomUUID();

        var pedidos = IntStream.range(0, 5)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> api.post("/internal/cargos", cargo(ana, "30", referencia), Cargo.class)))
                .toList();
        var cargos = pedidos.stream().map(CompletableFuture::join).map(OperacionesCreditoIntegracionTest::ok).toList();

        assertThat(cargos).filteredOn(Cargo::nuevo).hasSize(1);
        assertThat(cargos).extracting(Cargo::transaccionId).containsOnly(cargos.getFirst().transaccionId());
        assertThat(columna(ana, "saldo")).isEqualByComparingTo("70");
        assertThat(transacciones(referencia)).isEqualTo(1);
        assertThat(movimientos(ana)).isEqualTo(1);
    }

    @Test
    void apartarYLiberarConLaMismaReferenciaNoRepitenElMovimientoDelSaldo() {
        var ana = cliente(null);
        fondear(ana, "100");
        var aparta = Map.<String, Object>of("usuarioId", ana.id().valor(), "monto", "40", "referencia", "APA-" + UUID.randomUUID());
        var libera = Map.<String, Object>of("usuarioId", ana.id().valor(), "monto", "15", "referencia", "LIB-" + UUID.randomUUID());

        assertThat(ok(api.post("/internal/apartados", aparta, Monto.class)).monto()).isEqualByComparingTo("40");
        assertThat(ok(api.post("/internal/apartados", aparta, Monto.class)).monto()).isEqualByComparingTo("40");
        assertThat(columna(ana, "saldo_apartado")).isEqualByComparingTo("40");

        assertThat(ok(api.post("/internal/apartados/liberar", libera, Monto.class)).monto()).isEqualByComparingTo("15");
        assertThat(ok(api.post("/internal/apartados/liberar", libera, Monto.class)).monto()).isEqualByComparingTo("15");
        assertThat(columna(ana, "saldo_apartado")).isEqualByComparingTo("25");
        assertThat(columna(ana, "saldo")).isEqualByComparingTo("100");
    }

    @Test
    void elMismoReembolsoAlAvalDosVecesTransfiereUnaSolaVez() {
        var ana = cliente(null);
        var luis = cliente(null);
        fondear(ana, "100");
        var cuerpo = Map.<String, Object>of("deudor", ana.id().valor(), "aval", luis.id().valor(), "monto", "20",
                "referencia", "REEMB-" + UUID.randomUUID(), "descripcion", "Reembolso al aval");

        assertThat(ok(api.post("/internal/reembolsos-aval", cuerpo, Cargo.class)).nuevo()).isTrue();
        assertThat(ok(api.post("/internal/reembolsos-aval", cuerpo, Cargo.class)).nuevo()).isFalse();

        assertThat(columna(ana, "saldo")).isEqualByComparingTo("80");
        assertThat(columna(luis, "saldo")).isEqualByComparingTo("20");
        assertThat(movimientos(ana)).isEqualTo(1);
        assertThat(movimientos(luis)).isEqualTo(1);
    }

    @Test
    void losRechazosLleganConSuCodigo() {
        var ana = cliente(null);
        var sinSaldo = err(api.post("/internal/cargos", cargo(ana, "30", "CUO-" + UUID.randomUUID()), Cargo.class));
        assertThat(sinSaldo.estado()).isEqualTo(422);
        assertThat(sinSaldo.detalle()).contains("BI-07");

        var nadie = err(api.post("/internal/desembolsos",
                Map.of("usuarioId", 999_999_999L, "monto", "10", "referencia", "DES-" + UUID.randomUUID()), Abono.class));
        assertThat(nadie.estado()).isEqualTo(404);

        assertThat(api.get("/internal/billeteras/{u}/verificar-ingreso?monto={m}", Void.class, ana.id().valor(), "500").esOk())
                .isTrue();
        var excede = err(api.get("/internal/billeteras/{u}/verificar-ingreso?monto={m}", Void.class, ana.id().valor(),
                "99999999"));
        assertThat(excede.estado()).isEqualTo(422);
    }

    @Test
    void conRetencionActivaElCobroApartaElPorcentajeEnSuTransaccionYLoInforma() {
        var negocio = cliente("Bodega");
        var comprador = cliente(null);
        fondear(comprador, "1000");
        assertThat(api.post("/internal/retenciones/configurar",
                Map.of("usuarioId", negocio.id().valor(), "porcentaje", 10, "prestamoId", 77L), Void.class).esOk()).isTrue();

        assertThat(enviar.pagarNegocio(comprador.id(), negocio.celular(), Dinero.de("200"), UUID.randomUUID().toString()).esOk())
                .isTrue();

        assertThat(columna(negocio, "saldo")).isEqualByComparingTo("200");
        assertThat(columna(negocio, "saldo_apartado")).isEqualByComparingTo("20");
        var cobro = eventos.stream(CobroRecibido.class).filter(e -> e.usuarioId().equals(negocio.id())).findFirst().orElseThrow();
        assertThat(cobro.monto()).isEqualTo(Dinero.de("200"));
        assertThat(cobro.apartado()).isEqualTo(Dinero.de("20"));
        assertThat(jdbc.queryForObject("select monto from billetera.apartado where referencia = ?", BigDecimal.class,
                "RET-" + cobro.transaccionId())).isEqualByComparingTo("20");

        // Otro préstamo no la desactiva; el suyo, sí. Desactivar dos veces no es error.
        assertThat(api.post("/internal/retenciones/desactivar", Map.of("usuarioId", negocio.id().valor(), "prestamoId", 1L),
                Void.class).esOk()).isTrue();
        assertThat(retencionActiva(negocio)).isEqualTo(1);
        for (int i = 0; i < 2; i++) {
            assertThat(api.post("/internal/retenciones/desactivar", Map.of("usuarioId", negocio.id().valor(), "prestamoId", 77L),
                    Void.class).esOk()).isTrue();
        }
        assertThat(retencionActiva(negocio)).isZero();

        eventos.clear();
        assertThat(enviar.pagarNegocio(comprador.id(), negocio.celular(), Dinero.de("100"), UUID.randomUUID().toString()).esOk())
                .isTrue();
        assertThat(columna(negocio, "saldo_apartado")).isEqualByComparingTo("20");
        assertThat(eventos.stream(CobroRecibido.class).findFirst().orElseThrow().apartado()).isEqualTo(Dinero.CERO);
    }

    private int retencionActiva(Cliente c) {
        return jdbc.queryForObject("""
                select count(*) from billetera.retencion_activa r join billetera.billetera b on b.id = r.billetera_id
                where b.usuario_id = ?""", Integer.class, c.id().valor());
    }
}
