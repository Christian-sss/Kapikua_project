package com.projects.kapikua_api.asistente.infrastructure;

import com.projects.kapikua_api.asistente.application.port.out.BorradorRepositoryPort;
import com.projects.kapikua_api.asistente.application.port.out.ConversacionRepositoryPort;
import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Tarjeta;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** El SQL del adaptador contra PostgreSQL de verdad (base temporal con database/asistente/V1__base.sql). */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class PersistenciaAsistenteIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired ConversacionRepositoryPort repositorio;
    @Autowired BorradorRepositoryPort borradores;
    @Autowired JdbcClient jdbc;

    private final UsuarioId ana = new UsuarioId(ThreadLocalRandom.current().nextLong(8_000_000L, 9_000_000L));
    private final UsuarioId luis = new UsuarioId(ana.valor() + 1);
    private final OffsetDateTime ahora = OffsetDateTime.now();
    private final LocalDate hoy = LocalDate.now();

    @AfterEach
    void limpiar() {
        for (var u : List.of(ana, luis)) {
            repositorio.borrarTodas(u);
            jdbc.sql("delete from asistente.uso_diario where usuario_id = :u").param("u", u.valor()).update();
            jdbc.sql("delete from asistente.borrador where usuario_id = :u").param("u", u.valor()).update();
        }
    }

    @Test
    void guardaYLeeConversacionesSoloDelDuenoYDentroDelPlazo() {
        var c = repositorio.crear(ana, ahora);
        repositorio.agregar(c.id(), Mensaje.delCliente("¿Cómo pago mi cuota?", ahora));
        repositorio.agregar(c.id(), Mensaje.delAsistente("Con la pantalla de pagos.", ahora.plusSeconds(1)));

        assertThat(repositorio.porId(ana, c.id(), ahora.minusDays(90))).isPresent();
        assertThat(repositorio.porId(luis, c.id(), ahora.minusDays(90))).as("de otro cliente").isEmpty();
        assertThat(repositorio.porId(ana, c.id(), ahora.plusDays(1))).as("pasó el plazo").isEmpty();

        var lista = repositorio.listar(ana, ahora.minusDays(90));
        assertThat(lista).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo(c.id());
            assertThat(r.primerMensaje()).isEqualTo("¿Cómo pago mi cuota?");
        });
        assertThat(repositorio.listar(luis, ahora.minusDays(90))).isEmpty();
    }

    @Test
    void losUltimosMensajesVanEnOrdenYAgregarActualizaLaConversacion() {
        var c = repositorio.crear(ana, ahora);
        for (int i = 1; i <= 5; i++) repositorio.agregar(c.id(), Mensaje.delCliente("m" + i, ahora.plusSeconds(i)));

        assertThat(repositorio.ultimos(c.id(), 3)).extracting(Mensaje::texto).containsExactly("m3", "m4", "m5");
        assertThat(repositorio.ultimos(c.id(), Integer.MAX_VALUE)).hasSize(5);
        assertThat(repositorio.porId(ana, c.id(), ahora.minusDays(1)).orElseThrow().actualizada())
                .isAfterOrEqualTo(ahora.plusSeconds(5).minusNanos(1_000_000));
    }

    @Test
    void elCupoDiarioSeCuentaPorClienteYDia() {
        for (int i = 0; i < 3; i++) assertThat(repositorio.reservarMensaje(ana, hoy, 3)).isTrue();
        assertThat(repositorio.reservarMensaje(ana, hoy, 3)).isFalse();
        assertThat(repositorio.mensajesDelDia(ana, hoy)).isEqualTo(3);

        assertThat(repositorio.reservarMensaje(luis, hoy, 3)).as("otro cliente").isTrue();
        assertThat(repositorio.reservarMensaje(ana, hoy.plusDays(1), 3)).as("otro día").isTrue();
        assertThat(repositorio.mensajesDelDia(new UsuarioId(ana.valor() + 5), hoy)).isZero();
        assertThat(repositorio.reservarMensaje(ana, hoy.plusDays(2), 0)).isFalse();
    }

    @Test
    void conVariosMensajesAlMismoTiempoElLimiteNoSePasa() throws Exception {
        var hilos = 40;
        var salida = new CountDownLatch(1);
        try (var ejecutor = Executors.newFixedThreadPool(hilos)) {
            List<Future<Boolean>> resultados = new ArrayList<>();
            for (int i = 0; i < hilos; i++) {
                resultados.add(ejecutor.submit(() -> {
                    salida.await();
                    return repositorio.reservarMensaje(ana, hoy, 30);
                }));
            }
            salida.countDown();
            var aceptados = 0;
            for (var r : resultados) if (r.get()) aceptados++;
            assertThat(aceptados).isEqualTo(30);
        }
        assertThat(repositorio.mensajesDelDia(ana, hoy)).isEqualTo(30);
    }

    @Test
    void borrarEsDelDuenoYSeLlevaSusMensajes() {
        var c = repositorio.crear(ana, ahora);
        repositorio.agregar(c.id(), Mensaje.delCliente("Hola", ahora));

        assertThat(repositorio.borrar(luis, c.id())).isFalse();
        assertThat(repositorio.borrar(ana, c.id())).isTrue();
        assertThat(repositorio.borrar(ana, c.id())).isFalse();
        assertThat(jdbc.sql("select count(*) from asistente.mensaje where conversacion_id = :id").param("id", c.id())
                .query(Integer.class).single()).isZero();

        repositorio.crear(ana, ahora);
        repositorio.crear(ana, ahora);
        repositorio.crear(luis, ahora);
        assertThat(repositorio.borrarTodas(ana)).isEqualTo(2);
        assertThat(repositorio.listar(luis, ahora.minusDays(1))).hasSize(1);
    }

    @Test
    void laPurgaBorraSoloLoVencido() {
        var vieja = repositorio.crear(ana, ahora.minusDays(100));
        repositorio.agregar(vieja.id(), Mensaje.delCliente("Antigua", ahora.minusDays(100)));
        var reciente = repositorio.crear(ana, ahora.minusDays(10));
        repositorio.reservarMensaje(ana, hoy.minusDays(5), 30);

        assertThat(repositorio.purgar(ahora.minusDays(90), hoy.minusDays(1))).isGreaterThanOrEqualTo(1);

        assertThat(repositorio.porId(ana, vieja.id(), ahora.minusDays(365))).isEmpty();
        assertThat(repositorio.porId(ana, reciente.id(), ahora.minusDays(365))).isPresent();
        assertThat(repositorio.mensajesDelDia(ana, hoy.minusDays(5))).as("contador viejo purgado").isZero();
    }

    @Test
    void laTarjetaSeGuardaYSeLeeIgual() {
        var c = repositorio.crear(ana, ahora);
        var tarjeta = new Tarjeta("Tu saldo", List.of(new Tarjeta.Dato("Saldo disponible", "S/ 800.00")), "/billetera",
                "Ir a mi billetera", "Nota «con» comillas \"y\" tildes");
        repositorio.agregar(c.id(), Mensaje.delCliente("¿Mi saldo?", ahora));
        repositorio.agregar(c.id(), Mensaje.delAsistente("Te muestro tu saldo.", ahora, tarjeta));

        var leidos = repositorio.ultimos(c.id(), 10);
        assertThat(leidos.get(0).tarjeta()).isNull();
        assertThat(leidos.get(1).tarjeta()).isEqualTo(tarjeta);
    }

    @Test
    void elBorradorSoloLoLeeSuDuenoAntesDeVencer() {
        var b = Borrador.preparar(ana, new Interpretacion(Accion.SIMULAR_CREDITO, new java.math.BigDecimal("2000"), 8, null), ahora);
        borradores.guardar(b);

        assertThat(borradores.vigente(b.id(), ana, ahora.plusMinutes(1))).contains(b);
        assertThat(borradores.vigente(b.id(), luis, ahora.plusMinutes(1))).isEmpty();
        assertThat(borradores.vigente(b.id(), ana, ahora.plusMinutes(15))).isEmpty();

        var sinMonto = Borrador.preparar(ana, Interpretacion.de(Accion.RECARGAR), ahora.minusDays(3));
        borradores.guardar(sinMonto);
        assertThat(borradores.purgarVencidosAntesDe(ahora.minusDays(1))).isGreaterThanOrEqualTo(1);
        assertThat(borradores.vigente(b.id(), ana, ahora)).isPresent();
        assertThat(jdbc.sql("select count(*) from asistente.borrador where id = :id").param("id", sinMonto.id())
                .query(Integer.class).single()).isZero();
    }

    @Test
    void elTopeMensualDeLlamadasAlModeloEsAtomicoYSeReiniciaPorMes() throws Exception {
        var mes = LocalDate.of(2090, 1, 1);
        try {
            for (int i = 0; i < 3; i++) assertThat(repositorio.reservarLlamadaAlModelo(mes, 3)).isTrue();
            assertThat(repositorio.reservarLlamadaAlModelo(mes, 3)).isFalse();
            assertThat(repositorio.reservarLlamadaAlModelo(mes.plusMonths(1), 3)).as("otro mes").isTrue();
            assertThat(repositorio.reservarLlamadaAlModelo(mes.plusMonths(2), 0)).isFalse();

            var otro = mes.plusYears(1);
            var salida = new CountDownLatch(1);
            try (var ejecutor = Executors.newFixedThreadPool(30)) {
                List<Future<Boolean>> resultados = new ArrayList<>();
                for (int i = 0; i < 30; i++) resultados.add(ejecutor.submit(() -> { salida.await(); return repositorio.reservarLlamadaAlModelo(otro, 10); }));
                salida.countDown();
                var aceptadas = 0;
                for (var r : resultados) if (r.get()) aceptadas++;
                assertThat(aceptadas).isEqualTo(10);
            }
        } finally {
            jdbc.sql("delete from asistente.uso_modelo where mes >= :mes").param("mes", mes).update();
        }
    }
}
