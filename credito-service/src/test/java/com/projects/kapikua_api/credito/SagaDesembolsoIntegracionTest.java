package com.projects.kapikua_api.credito;

import com.projects.kapikua_api.BilleteraDePrueba;
import com.projects.kapikua_api.BilleteraDePrueba.FalloDesembolso;
import com.projects.kapikua_api.DatosDePrueba;
import com.projects.kapikua_api.UsuariosDePrueba;
import com.projects.kapikua_api.credito.dto.Destino;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.service.AceptacionService;
import com.projects.kapikua_api.credito.service.AvalService;
import com.projects.kapikua_api.credito.service.ConsultaCreditoService;
import com.projects.kapikua_api.credito.service.OriginacionService;
import com.projects.kapikua_api.credito.service.SagaDesembolso;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Saga del desembolso (CU-10, fase 7) sobre la base: con billetera-service caído el préstamo queda PENDIENTE_DESEMBOLSO
 * (sin cuotas ni fecha), bloquea otro crédito y el reintento lo deja VIGENTE con un solo abono. Si billetera rechaza el
 * abono, el préstamo queda ANULADO, el aval libre y el cliente puede volver a solicitar.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class SagaDesembolsoIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired UsuariosDePrueba usuarios;
    @Autowired OriginacionService originacion;
    @Autowired AvalService avales;
    @Autowired AceptacionService aceptar;
    @Autowired ConsultaCreditoService consultar;
    @Autowired SagaDesembolso saga;
    @Autowired BilleteraDePrueba billetera;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    DatosDePrueba datos;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(usuarios, jdbc, clock);
    }

    @AfterEach
    void billeteraVuelve() {
        billetera.fallarDesembolsos(FalloDesembolso.NINGUNO);
    }

    private static <T> T ok(Result<T, ErrorCredito> r) {
        if (r instanceof Result.Err<T, ErrorCredito> e) throw new AssertionError("Se esperaba Ok y fue " + e.error());
        return ((Result.Ok<T, ErrorCredito>) r).valor();
    }

    private static ErrorCredito err(Result<?, ErrorCredito> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<?, ErrorCredito>) r).error();
    }

    /** Cliente con oferta CONFIRMADA y su aval aceptado, listo para aceptar. Devuelve el id de la oferta. */
    private Long ofertaLista(DatosDePrueba.Cliente ana, DatosDePrueba.Cliente aval) {
        datos.conHistoriaDeCobros(ana.id());
        var r = ok(originacion.solicitar(ana.id(), Dinero.de("1000"), 8, Destino.CAPITAL_TRABAJO, true));
        ok(avales.designar(ana.id(), r.ofertaId(), aval.celular()));
        var inv = ok(avales.invitacion(aval.id(), r.ofertaId()));
        ok(avales.responder(aval.id(), r.ofertaId(), true, inv.codigoMostrado(), "Chrome/Android"));
        return r.ofertaId();
    }

    private Long aceptarOferta(UsuarioId u, Long ofertaId) {
        var hoja = ok(aceptar.hojaResumen(u, ofertaId));
        return ok(aceptar.aceptar(u, ofertaId, hoja.codigoMostrado(), "Chrome/Android", true));
    }

    private String estado(Long prestamoId) {
        return jdbc.queryForObject("select estado from credito.prestamo where id = ?", String.class, prestamoId);
    }

    private int cuotas(Long prestamoId) {
        return jdbc.queryForObject("select count(*) from credito.cuota where prestamo_id = ?", Integer.class, prestamoId);
    }

    private int abonos(String referencia) {
        return jdbc.queryForObject("select count(*) from billetera.transaccion where tipo = 'DESEMBOLSO' and referencia = ?",
                Integer.class, referencia);
    }

    private String referencia(Long prestamoId) {
        return "DES-" + jdbc.queryForObject("select codigo_credito_efa from credito.prestamo where id = ?", String.class, prestamoId);
    }

    @Test
    void conBilleteraCaidaQuedaPendienteYElReintentoLoDesembolsaUnaVez() {
        var ana = datos.cliente('0');
        var ofertaId = ofertaLista(ana, datos.cliente('5'));
        var saldoAntes = datos.saldo(ana.id());
        billetera.fallarDesembolsos(FalloDesembolso.CAIDA);

        var prestamoId = aceptarOferta(ana.id(), ofertaId);

        assertThat(estado(prestamoId)).isEqualTo("PENDIENTE_DESEMBOLSO");
        assertThat(cuotas(prestamoId)).isZero();
        assertThat(jdbc.queryForObject("select fecha_desembolso is null from credito.prestamo where id = ?", Boolean.class, prestamoId)).isTrue();
        assertThat(jdbc.queryForObject("select estado from credito.oferta where id = ?", String.class, ofertaId)).isEqualTo("ACEPTADA");
        assertThat(datos.saldo(ana.id())).isEqualByComparingTo(saldoAntes);
        var panel = consultar.panel(ana.id());
        assertThat(panel.prestamo()).isNull();
        assertThat(panel.desembolsoPendiente()).isTrue();
        assertThat(err(originacion.solicitar(ana.id(), Dinero.de("500"), 8, Destino.OTRO, true)))
                .isInstanceOf(ErrorCredito.PrestamoActivoExistente.class);

        saga.reintentarPendientes();
        assertThat(estado(prestamoId)).isEqualTo("PENDIENTE_DESEMBOLSO");

        billetera.fallarDesembolsos(FalloDesembolso.NINGUNO);
        saga.reintentarPendientes();
        saga.reintentarPendientes();
        assertThat(saga.avanzar(prestamoId).estado()).isEqualTo(SagaDesembolso.Estado.DESEMBOLSADO);

        assertThat(estado(prestamoId)).isEqualTo("VIGENTE");
        assertThat(cuotas(prestamoId)).isEqualTo(8);
        assertThat(abonos(referencia(prestamoId))).isEqualTo(1);
        var monto = jdbc.queryForObject("select monto from credito.prestamo where id = ?", java.math.BigDecimal.class, prestamoId);
        assertThat(datos.saldo(ana.id())).isEqualByComparingTo(saldoAntes.add(monto));
        panel = consultar.panel(ana.id());
        assertThat(panel.prestamo().estado()).isEqualTo("VIGENTE");
        assertThat(panel.desembolsoPendiente()).isFalse();
        assertThat(billetera.porcentajeRetenido(ana.id())).isPresent();
    }

    @Test
    void siBilleteraRechazaElAbonoSeAnulaYElClientePuedeVolverASolicitar() {
        var ana = datos.cliente('0');
        var luis = datos.cliente('5');
        var ofertaId = ofertaLista(ana, luis);
        var hoja = ok(aceptar.hojaResumen(ana.id(), ofertaId));
        billetera.fallarDesembolsos(FalloDesembolso.RECHAZO);

        var e = err(aceptar.aceptar(ana.id(), ofertaId, hoja.codigoMostrado(), "Chrome/Android", true));

        assertThat(e).isInstanceOf(ErrorCredito.DesembolsoAnulado.class);
        assertThat(e.mensaje()).contains("La billetera está bloqueada.");
        var prestamoId = jdbc.queryForObject("select id from credito.prestamo where oferta_id = ?", Long.class, ofertaId);
        assertThat(estado(prestamoId)).isEqualTo("ANULADO");
        assertThat(cuotas(prestamoId)).isZero();
        assertThat(abonos(referencia(prestamoId))).isZero();
        assertThat(jdbc.queryForObject("select estado from credito.aval where oferta_id = ?", String.class, ofertaId))
                .isEqualTo("LIBERADO");
        var panel = consultar.panel(ana.id());
        assertThat(panel.prestamo()).isNull();
        assertThat(panel.desembolsoAnulado()).isTrue();
        assertThat(saga.reintentarPendientes()).isZero();

        billetera.fallarDesembolsos(FalloDesembolso.NINGUNO);
        var otra = ok(originacion.solicitar(ana.id(), Dinero.de("500"), 8, Destino.OTRO, true));
        assertThat(otra.ofertaId()).isNotEqualTo(ofertaId);
        assertThat(consultar.panel(ana.id()).desembolsoAnulado()).isFalse();
    }
}
