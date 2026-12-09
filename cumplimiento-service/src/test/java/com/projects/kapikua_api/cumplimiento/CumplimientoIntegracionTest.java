package com.projects.kapikua_api.cumplimiento;

import com.projects.kapikua_api.cumplimiento.application.port.out.AlertaRepositoryPort;
import com.projects.kapikua_api.cumplimiento.application.port.out.DatosClientePort;
import com.projects.kapikua_api.cumplimiento.application.port.out.SupervisionBilleteraPort;
import com.projects.kapikua_api.cumplimiento.application.port.in.ResumenAlerta;
import com.projects.kapikua_api.cumplimiento.application.port.in.VistaReclamo;
import com.projects.kapikua_api.cumplimiento.domain.error.ErrorCumplimiento;
import com.projects.kapikua_api.cumplimiento.domain.model.EstadoAlerta;
import com.projects.kapikua_api.cumplimiento.domain.model.EstadoReclamo;
import com.projects.kapikua_api.cumplimiento.domain.model.MotivoReclamo;
import com.projects.kapikua_api.cumplimiento.domain.model.OperacionObservada;
import com.projects.kapikua_api.cumplimiento.domain.model.ReglaAlerta;
import com.projects.kapikua_api.cumplimiento.application.service.AlertaService;
import com.projects.kapikua_api.cumplimiento.application.service.ReclamoService;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.DiferenciaConciliacion;
import com.projects.kapikua_api.shared.evento.TransaccionRegistrada;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cumplimiento contra su propia base (script database/cumplimiento/V1__base.sql). Billetera e identidad ya no están en
 * este proceso: se reemplazan por un doble que guarda lo que ven (operaciones, titulares, bloqueos). Las llamadas REST
 * reales se prueban aparte, con un servidor simulado.
 */
@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=false")
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class CumplimientoIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    /** Billetera e identidad en memoria. */
    static class ContextosDoble implements SupervisionBilleteraPort, DatosClientePort {
        final Map<Long, List<OperacionObservada>> operaciones = new HashMap<>();
        final Map<Long, UsuarioId> titulares = new HashMap<>();
        final Map<UsuarioId, DatosCliente> clientes = new HashMap<>();
        final Map<Long, String> bloqueos = new HashMap<>();
        final Set<String> operacionesDeUsuario = new HashSet<>();

        @Override public List<OperacionObservada> operaciones(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta) {
            return operaciones.getOrDefault(billeteraId, List.of()).stream()
                    .filter(o -> !o.fecha().isBefore(desde) && o.fecha().isBefore(hasta)).toList();
        }
        @Override public Optional<UsuarioId> titular(Long billeteraId) { return Optional.ofNullable(titulares.get(billeteraId)); }
        @Override public boolean billeteraBloqueada(Long billeteraId) { return bloqueos.containsKey(billeteraId); }
        @Override public Optional<String> bloquear(Long billeteraId, String motivo) {
            bloqueos.put(billeteraId, motivo);
            return Optional.empty();
        }
        @Override public boolean operacionDelUsuario(UsuarioId usuarioId, Long transaccionId) {
            return operacionesDeUsuario.contains(usuarioId.valor() + ":" + transaccionId);
        }
        @Override public Optional<DatosCliente> cliente(UsuarioId usuarioId) { return Optional.ofNullable(clientes.get(usuarioId)); }
        @Override public RecargasYRetiros recargasYRetiros(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta) {
            return new RecargasYRetiros(Dinero.CERO, Dinero.CERO);
        }
    }

    @TestConfiguration
    static class Dobles {
        @Bean @Primary
        ContextosDoble contextosDoble() {
            return new ContextosDoble();
        }
    }

    @Autowired ContextosDoble contextos;
    @Autowired AlertaService alertas;
    @Autowired AlertaRepositoryPort repositorioDeAlertas;
    @Autowired ReclamoService reclamos;
    @Autowired ConsumoIdempotente consumo;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;

    static final AtomicLong IDS = new AtomicLong(ThreadLocalRandom.current().nextLong(1_000_000, 900_000_000));

    record Cliente(UsuarioId id, Long billeteraId, String dni) {}

    private Cliente cliente() {
        var id = new UsuarioId(IDS.incrementAndGet());
        var billetera = IDS.incrementAndGet();
        var dni = String.valueOf(10_000_000 + ThreadLocalRandom.current().nextInt(89_999_999));
        contextos.titulares.put(billetera, id);
        contextos.clientes.put(id, new DatosClientePort.DatosCliente("Cliente " + id.valor(), "****" + dni.substring(4)));
        return new Cliente(id, billetera, dni);
    }

    private static <T> T ok(Result<T, ErrorCumplimiento> r) {
        if (r instanceof Result.Err<T, ErrorCumplimiento> e) throw new AssertionError("Se esperaba Ok y fue " + e.error());
        return ((Result.Ok<T, ErrorCumplimiento>) r).valor();
    }

    private static ErrorCumplimiento error(Result<?, ErrorCumplimiento> r) {
        assertThat(r.esOk()).isFalse();
        return ((Result.Err<?, ErrorCumplimiento>) r).error();
    }

    /** El cliente paga a un negocio: billetera lo registra y publica el evento que cumplimiento evalúa. */
    private Long pago(Cliente c, String monto) {
        var tx = IDS.incrementAndGet();
        var fecha = OffsetDateTime.now(clock);
        var operacion = new OperacionObservada(tx, "PAGO_NEGOCIO", Dinero.de(monto), fecha);
        contextos.operaciones.computeIfAbsent(c.billeteraId(), k -> new ArrayList<>()).add(operacion);
        contextos.operacionesDeUsuario.add(c.id().valor() + ":" + tx);
        alertas.evaluar(new TransaccionRegistrada(tx, "PAGO_NEGOCIO", Dinero.de(monto), c.billeteraId(), IDS.incrementAndGet(), fecha));
        return tx;
    }

    private List<String> reglasDe(Cliente c) {
        return jdbc.queryForList("select regla from cumplimiento.alerta where billetera_id = ? order by id", String.class, c.billeteraId());
    }

    private Long alertaDe(Cliente c, ReglaAlerta regla) {
        return jdbc.queryForObject("select id from cumplimiento.alerta where billetera_id = ? and regla = ?", Long.class,
                c.billeteraId(), regla.name());
    }

    @Test
    void unPagoCercaDelTopeGeneraUnaAlertaConElDniEnmascarado() {
        var ana = cliente();
        var tx = pago(ana, "3000");
        assertThat(reglasDe(ana)).containsExactly("CERCA_DEL_TOPE");

        var pendiente = alertas.pendientes().stream().filter(a -> a.regla() == ReglaAlerta.CERCA_DEL_TOPE
                && a.cliente().nombre().equals("Cliente " + ana.id().valor())).findFirst();
        assertThat(pendiente).isPresent();
        assertThat(pendiente.get().cliente().dniEnmascarado()).isNotEqualTo(ana.dni()).contains("*");

        var detalle = ok(alertas.detalle(pendiente.get().id()));
        assertThat(detalle.transaccionId()).isEqualTo(tx);
        assertThat(detalle.operaciones()).extracting(o -> o.transaccionId()).contains(tx);
    }

    @Test
    void tresPagosQueSuperanElTopeSonFraccionamientoUnaSolaVez() {
        var ana = cliente();
        pago(ana, "1200");
        pago(ana, "1200");
        assertThat(reglasDe(ana)).isEmpty();
        pago(ana, "1200");
        pago(ana, "1200");
        assertThat(reglasDe(ana)).containsExactly("FRACCIONAMIENTO");
    }

    @Test
    void cincoPagosEnDiezMinutosSonTransferenciasSeguidas() {
        var ana = cliente();
        for (int i = 0; i < 6; i++) pago(ana, "10");
        assertThat(reglasDe(ana)).containsExactly("TRANSFERENCIAS_SEGUIDAS");
    }

    @Test
    void escalarConBloqueoPideBloquearLaBilleteraYLaDecisionEsDefinitiva() {
        var ana = cliente();
        var admin = cliente();
        pago(ana, "3000");
        var alerta = alertaDe(ana, ReglaAlerta.CERCA_DEL_TOPE);

        assertThat(error(alertas.revisar(alerta, admin.id(), EstadoAlerta.DESCARTADA, "Normal", true, "Motivo")))
                .isInstanceOf(ErrorCumplimiento.BloqueoSoloAlEscalar.class);
        assertThat(error(alertas.revisar(alerta, admin.id(), EstadoAlerta.ESCALADA, "Revisar origen", true, "")))
                .isInstanceOf(ErrorCumplimiento.MotivoBloqueoInvalido.class);
        assertThat(contextos.bloqueos).doesNotContainKey(ana.billeteraId());

        ok(alertas.revisar(alerta, admin.id(), EstadoAlerta.ESCALADA, "Origen de fondos no claro", true, "Alerta escalada a cumplimiento"));
        var fila = jdbc.queryForMap("select estado, comentario, revisado_por, fecha_revision from cumplimiento.alerta where id = ?", alerta);
        assertThat(fila.get("estado")).isEqualTo("ESCALADA");
        assertThat(fila.get("revisado_por")).isEqualTo(admin.id().valor());
        assertThat(contextos.bloqueos).containsEntry(ana.billeteraId(), "Alerta escalada a cumplimiento");

        assertThat(error(alertas.revisar(alerta, admin.id(), EstadoAlerta.DESCARTADA, "Cambio de opinión", false, "")))
                .isInstanceOf(ErrorCumplimiento.AlertaYaRevisada.class);
        assertThat(ok(alertas.detalle(alerta)).billeteraBloqueada()).isTrue();
        assertThat(alertas.revisadas(50)).extracting(ResumenAlerta::id).contains(alerta);
    }

    @Test
    void siBilleteraNoPuedeBloquearLaRevisionSeDeshace() {
        var ana = cliente();
        var admin = cliente();
        pago(ana, "3000");
        var alerta = alertaDe(ana, ReglaAlerta.CERCA_DEL_TOPE);
        var fallando = new ContextosDoble() {
            @Override public Optional<String> bloquear(Long billeteraId, String motivo) { return Optional.of("billetera caída"); }
        };
        var servicio = new AlertaService(repositorioDeAlertas, fallando, fallando, null,
                new com.projects.kapikua_api.shared.infrastructure.EjecutorTransaccionalSpring(
                        new org.springframework.transaction.support.TransactionTemplate(
                                new org.springframework.jdbc.support.JdbcTransactionManager(jdbc.getDataSource()))), clock);

        var r = servicio.revisar(alerta, admin.id(), EstadoAlerta.ESCALADA, "Origen de fondos no claro", true, "Escalada a cumplimiento");

        assertThat(error(r)).isInstanceOf(ErrorCumplimiento.BloqueoFallido.class);
        assertThat(jdbc.queryForObject("select estado from cumplimiento.alerta where id = ?", String.class, alerta))
                .as("la alerta sigue pendiente").isEqualTo("PENDIENTE");
    }

    @Test
    void descartarNoBloqueaLaBilletera() {
        var ana = cliente();
        pago(ana, "3000");
        ok(alertas.revisar(alertaDe(ana, ReglaAlerta.CERCA_DEL_TOPE), cliente().id(),
                EstadoAlerta.DESCARTADA, "Venta de temporada, habitual", false, ""));
        assertThat(contextos.bloqueos).doesNotContainKey(ana.billeteraId());
    }

    @Test
    void unaDiferenciaDeConciliacionQuedaComoUnaSolaAlertaPorReferencia() {
        var ana = cliente();
        var referencia = "REC-" + IDS.incrementAndGet() + "-20261206";
        var diferencia = new DiferenciaConciliacion(ana.billeteraId(), referencia, "Pagado sin notificación", OffsetDateTime.now(clock));

        assertThat(alertas.registrarDiferencia(diferencia)).isTrue();
        assertThat(alertas.registrarDiferencia(new DiferenciaConciliacion(ana.billeteraId(), referencia, "Otra vez", OffsetDateTime.now(clock))))
                .as("la misma referencia no se registra dos veces").isFalse();

        var filas = jdbc.queryForList("select * from cumplimiento.alerta where referencia = ?", referencia);
        assertThat(filas).hasSize(1);
        assertThat(filas.getFirst()).containsEntry("regla", "CONCILIACION").containsEntry("estado", "PENDIENTE");
        assertThat(filas.getFirst().get("transaccion_id")).isNull();
    }

    @Test
    void unEventoRepetidoSeProcesaUnaSolaVez() {
        var id = UUID.randomUUID();
        var veces = new java.util.concurrent.atomic.AtomicInteger();

        assertThat(consumo.procesar(id, veces::incrementAndGet)).isTrue();
        assertThat(consumo.procesar(id, veces::incrementAndGet)).isFalse();

        assertThat(veces).hasValue(1);
        assertThat(jdbc.queryForObject("select count(*) from evento_procesado where id_evento = ?::uuid", Integer.class, id.toString()))
                .isEqualTo(1);
    }

    @Test
    void elClienteRegistraUnReclamoConCodigoYPlazoYElAdministradorResponde() {
        var ana = cliente();
        var luis = cliente();
        var tx = pago(ana, "100");

        assertThat(error(reclamos.registrar(luis.id(), MotivoReclamo.OPERACION, "No reconozco esta operación", tx)))
                .isInstanceOf(ErrorCumplimiento.OperacionAjena.class);

        var r = ok(reclamos.registrar(ana.id(), MotivoReclamo.OPERACION, "El pago no se reflejó a tiempo", tx));
        var hoy = LocalDate.now(clock);
        assertThat(r.codigo()).matches("R-" + hoy.getYear() + "-\\d{6}").endsWith(String.format("%06d", r.id()));
        assertThat(r.detalle()).startsWith("Operación N° " + tx + ": ");
        assertThat(r.fechaLimite()).isAfter(hoy.plusDays(14));
        assertThat(r.diasHabilesRestantes()).isEqualTo(15);

        assertThat(reclamos.deUsuario(ana.id())).extracting(VistaReclamo::codigo).containsExactly(r.codigo());
        assertThat(error(reclamos.delUsuario(luis.id(), r.id()))).isInstanceOf(ErrorCumplimiento.ReclamoNoEncontrado.class);
        assertThat(reclamos.pendientes()).extracting(VistaReclamo::id).contains(r.id());
        assertThat(ok(reclamos.detalle(r.id())).cliente().dniEnmascarado()).contains("*");

        var limiteAntes = r.fechaLimite();
        ok(reclamos.prorrogar(r.id(), "Esperamos el reporte del negocio"));
        assertThat(error(reclamos.prorrogar(r.id(), "Otra prórroga más"))).isInstanceOf(ErrorCumplimiento.ProrrogaYaRegistrada.class);
        assertThat(ok(reclamos.delUsuario(ana.id(), r.id())).fechaLimite()).isAfter(limiteAntes.plusDays(14));

        ok(reclamos.responder(r.id(), luis.id(), "El pago se acreditó; el retraso fue del sistema."));
        assertThat(error(reclamos.responder(r.id(), luis.id(), "Respuesta duplicada del reclamo")))
                .isInstanceOf(ErrorCumplimiento.ReclamoYaAtendido.class);
        var atendido = ok(reclamos.delUsuario(ana.id(), r.id()));
        assertThat(atendido.estado()).isEqualTo(EstadoReclamo.ATENDIDO);
        assertThat(atendido.respuesta()).startsWith("El pago se acreditó");
        assertThat(reclamos.pendientes()).extracting(VistaReclamo::id).doesNotContain(r.id());
        assertThat(reclamos.atendidos(50)).extracting(VistaReclamo::id).contains(r.id());
    }

    @Test
    void losReclamosPendientesSeOrdenanPorFechaLimite() {
        var ana = cliente();
        var primero = ok(reclamos.registrar(ana.id(), MotivoReclamo.OTRO, "Primer reclamo de prueba", null));
        var segundo = ok(reclamos.registrar(ana.id(), MotivoReclamo.CREDITO, "Segundo reclamo de prueba", null));
        jdbc.update("update cumplimiento.reclamo set fecha_limite = current_date + 1 where id = ?", segundo.id());
        var ids = reclamos.pendientes().stream().map(VistaReclamo::id).toList();
        assertThat(ids.indexOf(segundo.id())).isLessThan(ids.indexOf(primero.id()));
        assertThat(ok(reclamos.detalle(segundo.id())).cercaDelLimite()).isTrue();
    }
}
