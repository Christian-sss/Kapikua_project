package com.projects.kapikua_api.credito;

import com.projects.kapikua_api.BilleteraDePrueba;
import com.projects.kapikua_api.UsuariosDePrueba;
import com.projects.kapikua_api.VentasDePrueba;
import com.projects.kapikua_api.DatosDePrueba;
import com.projects.kapikua_api.credito.service.AceptacionService;
import com.projects.kapikua_api.credito.service.CobranzaService;
import com.projects.kapikua_api.credito.service.ConsultaCreditoService;
import com.projects.kapikua_api.credito.service.AvalService;
import com.projects.kapikua_api.credito.service.PagosService;
import com.projects.kapikua_api.credito.service.OriginacionService;
import com.projects.kapikua_api.credito.dto.DetallePrestamo;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.model.ModalidadPago;
import com.projects.kapikua_api.credito.dto.Destino;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class CobranzaIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired UsuariosDePrueba usuarios;
    @Autowired OriginacionService originacion;
    @Autowired AvalService avales;
    @Autowired AceptacionService aceptar;
    @Autowired ConsultaCreditoService consultar;
    @Autowired CobranzaService cobranza;
    @Autowired PagosService pagos;
    @Autowired VentasDePrueba ventas;
    @Autowired BilleteraDePrueba billetera;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    DatosDePrueba datos;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(usuarios, jdbc, clock);
    }

    private record Escenario(DatosDePrueba.Cliente ana, DatosDePrueba.Cliente luis, Long prestamoId) {}

    private static <T> T ok(Result<T, ErrorCredito> r) {
        if (r instanceof Result.Err<T, ErrorCredito> e) throw new AssertionError("Se esperaba Ok y fue " + e.error());
        return ((Result.Ok<T, ErrorCredito>) r).valor();
    }

    private Escenario prestamoConAval() {
        var ana = datos.cliente('0');
        datos.conHistoriaDeCobros(ana.id());
        var luis = datos.cliente('5');
        var r = ok(originacion.solicitar(ana.id(), Dinero.de("3000"), 8, Destino.CAPITAL_TRABAJO, true));
        ok(avales.designar(ana.id(), r.ofertaId(), luis.celular()));
        var inv = ok(avales.invitacion(luis.id(), r.ofertaId()));
        ok(avales.responder(luis.id(), r.ofertaId(), true, inv.codigoMostrado(), "x"));
        var hoja = ok(aceptar.hojaResumen(ana.id(), r.ofertaId()));
        return new Escenario(ana, luis, ok(aceptar.aceptar(ana.id(), r.ofertaId(), hoja.codigoMostrado(), "x", true)));
    }

    /** Un pago a negocio: billetera aparta la retención activa y créditos procesa el CobroRecibido (CU-06). */
    private BilleteraDePrueba.Venta leCompran(DatosDePrueba.Cliente destino, String monto) {
        var comprador = datos.cliente('1');
        datos.fondear(comprador.id(), "3000");
        return ventas.vender(comprador.id(), destino.id(), Dinero.de(monto));
    }

    private DetallePrestamo prestamo(UsuarioId u) {
        return consultar.panel(u).prestamo();
    }

    private LocalDate vencimiento(UsuarioId u, int cuota) {
        return prestamo(u).cuotas().get(cuota - 1).getFechaVencimiento();
    }

    private BigDecimal apartado(UsuarioId u) {
        return jdbc.queryForObject("select saldo_apartado from billetera.billetera where usuario_id = ?", BigDecimal.class, u.valor());
    }

    private int pagos(Long prestamoId, String origen) {
        return jdbc.queryForObject("select count(*) from credito.pago where prestamo_id = ? and origen = ?", Integer.class,
                prestamoId, origen);
    }

    private String estadoAval(Long prestamoId) {
        return jdbc.queryForObject("""
                select a.estado from credito.aval a join credito.prestamo p on p.oferta_id = a.oferta_id
                where p.id = ? and a.estado <> 'RECHAZADO'""", String.class, prestamoId);
    }

    private void sinSaldo(UsuarioId u) {
        jdbc.update("update billetera.billetera set saldo = 0, saldo_apartado = 0, version = version + 1 where usuario_id = ?", u.valor());
        jdbc.update("""
                update credito.cuota set monto_apartado = 0
                where prestamo_id in (select id from credito.prestamo where usuario_id = ?)""", u.valor());
    }

    @Test
    void cadaVentaApartaElPorcentajeParaLaCuota() {
        var e = prestamoConAval();
        leCompran(e.ana(), "500");
        assertThat(apartado(e.ana().id())).isEqualByComparingTo("25.00");
        assertThat(prestamo(e.ana().id()).cuotas().getFirst().getMontoApartado()).isEqualTo(Dinero.de("25"));
        assertThat(jdbc.queryForObject("""
                select count(*) from credito.retencion r join credito.cuota c on c.id = r.cuota_id
                where c.prestamo_id = ? and r.origen = 'DEUDOR'""", Integer.class, e.prestamoId())).isEqualTo(1);
    }

    @Test
    void alDesembolsarSeConfiguraLaRetencionYBilleteraApartaEnElCobro() {
        var e = prestamoConAval();
        assertThat(billetera.porcentajeRetenido(e.ana().id())).isPresent();
        var venta = leCompran(e.ana(), "500");
        assertThat(venta.apartado()).isEqualTo(Dinero.de("25"));
        assertThat(apartado(e.ana().id())).isEqualByComparingTo("25.00");
    }

    @Test
    void sinRetencionConfiguradaCreditoApartaLaDiferenciaYLoQueSobraSeLibera() {
        var e = prestamoConAval();
        // Como si billetera no hubiera recibido la configuración: créditos aparta lo que la cuota pide.
        billetera.desactivarRetencion(e.ana().id(), e.prestamoId());
        assertThat(leCompran(e.ana(), "500").apartado()).isEqualTo(Dinero.CERO);
        assertThat(apartado(e.ana().id())).isEqualByComparingTo("25.00");
        assertThat(prestamo(e.ana().id()).cuotas().getFirst().getMontoApartado()).isEqualTo(Dinero.de("25"));

        // Una venta grande: billetera aparta el porcentaje entero, la cuota pide solo lo que le falta y el resto vuelve.
        billetera.configurarRetencion(e.ana().id(), 5, e.prestamoId());
        var falta = prestamo(e.ana().id()).cuotas().getFirst().faltaPorApartar();
        assertThat(falta.menorQue(Dinero.de("145"))).isTrue();
        var venta = leCompran(e.ana(), "2900");
        assertThat(venta.apartado()).isEqualTo(Dinero.de("145"));
        assertThat(apartado(e.ana().id())).isEqualByComparingTo(Dinero.de("25").sumar(falta).valor());
    }

    @Test
    void elCobroDiarioCobraLaCuotaYNoRepite() {
        var e = prestamoConAval();
        leCompran(e.ana(), "500");
        var hoy = vencimiento(e.ana().id(), 1);
        var saldoAntes = datos.saldo(e.ana().id());
        var cuota1 = prestamo(e.ana().id()).cuotas().getFirst().total();

        cobranza.ejecutarCobroDiario(hoy);
        cobranza.ejecutarCobroDiario(hoy);

        var p = prestamo(e.ana().id());
        assertThat(p.cuotas().getFirst().getEstado()).isEqualTo("PAGADA");
        assertThat(p.estado()).isEqualTo("VIGENTE");
        assertThat(pagos(e.prestamoId(), "DEUDOR")).isEqualTo(1);
        assertThat(datos.saldo(e.ana().id())).isEqualByComparingTo(saldoAntes.subtract(cuota1.valor()));
        assertThat(apartado(e.ana().id())).isEqualByComparingTo("0");
    }

    @Test
    void siBilleteraYaCobroLaCuotaPeroNoSeRegistroSeRegistraSinCobrarOtraVez() {
        var e = prestamoConAval();
        var hoy = vencimiento(e.ana().id(), 1);
        var cuota1 = prestamo(e.ana().id()).cuotas().getFirst();
        // Un intento anterior cobró en billetera con la referencia de hoy y se cayó antes de registrar el pago aquí.
        jdbc.update("insert into billetera.transaccion (tipo, monto, referencia, descripcion) values ('PAGO_CUOTA', ?, ?, 'Cuota 1')",
                cuota1.total().valor(), "CUO-" + cuota1.getId() + "-" + hoy);
        jdbc.update("update billetera.billetera set saldo = saldo - ?, version = version + 1 where usuario_id = ?",
                cuota1.total().valor(), e.ana().id().valor());
        var saldoAntes = datos.saldo(e.ana().id());

        cobranza.ejecutarCobroDiario(hoy);
        cobranza.ejecutarCobroDiario(hoy);

        assertThat(prestamo(e.ana().id()).cuotas().getFirst().getEstado()).isEqualTo("PAGADA");
        assertThat(pagos(e.prestamoId(), "DEUDOR")).isEqualTo(1);
        assertThat(datos.saldo(e.ana().id())).isEqualByComparingTo(saldoAntes);
        assertThat(jdbc.queryForObject("select count(*) from billetera.transaccion where referencia like ?", Integer.class,
                "CUO-" + cuota1.getId() + "-%")).isEqualTo(1);
    }

    @Test
    void moraYEscalamientoAlAvalHastaQueSusVentasCubrenLoVencido() {
        var e = prestamoConAval();
        sinSaldo(e.ana().id());
        var v1 = vencimiento(e.ana().id(), 1);

        cobranza.ejecutarCobroDiario(v1);
        var p = prestamo(e.ana().id());
        assertThat(p.estado()).isEqualTo("EN_MORA");
        assertThat(p.cuotasVencidas()).isEqualTo(1);

        cobranza.ejecutarCobroDiario(v1.plusDays(8));
        assertThat(estadoAval(e.prestamoId())).isEqualTo("ACEPTADO");
        assertThat(prestamo(e.ana().id()).cuotas().getFirst().getInteresMoratorio().esCero()).isFalse();

        cobranza.ejecutarCobroDiario(v1.plusDays(9));
        assertThat(jdbc.queryForObject("""
                select a.fecha_aviso is not null from credito.aval a join credito.prestamo p on p.oferta_id = a.oferta_id
                where p.id = ? and a.estado = 'ACEPTADO'""", Boolean.class, e.prestamoId())).isTrue();
        assertThat(consultar.panel(e.luis().id()).garantias()).singleElement()
                .satisfies(g -> assertThat(g.cuotasVencidas()).isGreaterThan(0));

        cobranza.ejecutarCobroDiario(v1.plusDays(15));
        assertThat(estadoAval(e.prestamoId())).isEqualTo("ACTIVADO");
        // RN-26 (un atraso de 9 a 30 días baja un nivel) lo aplica evaluacion-service al recibir AtrasoDetectado.

        var vencido = prestamo(e.ana().id()).vencido();
        leCompran(e.luis(), "3000");
        assertThat(pagos(e.prestamoId(), "AVAL")).isGreaterThan(0);
        var despues = prestamo(e.ana().id());
        if (despues != null) {
            assertThat(despues.vencido().menorQue(vencido)).isTrue();
        }

        // RN-33: lo que pagó el aval es deuda de Ana con Luis, sin intereses; Ana puede reembolsarle por adelantado.
        var pagado = jdbc.queryForObject("""
                select a.monto_pagado from credito.aval a join credito.prestamo p on p.oferta_id = a.oferta_id
                where p.id = ? and a.estado <> 'RECHAZADO'""", BigDecimal.class, e.prestamoId());
        assertThat(pagado).isPositive();
        assertThat(consultar.panel(e.ana().id()).deudaConAval().pendiente()).isEqualTo(Dinero.de(pagado));
        assertThat(consultar.panel(e.luis().id()).garantias())
                .anySatisfy(g -> assertThat(g.pagado()).isEqualTo(Dinero.de(pagado)));

        datos.fondear(e.ana().id(), "1000");
        var saldoLuis = datos.saldo(e.luis().id());
        assertThat(ok(cobranza.reembolsarAvalPorAdelantado(e.ana().id(), null))).isEqualTo(Dinero.CERO);
        assertThat(datos.saldo(e.luis().id())).isEqualByComparingTo(saldoLuis.add(pagado));
        assertThat(consultar.panel(e.ana().id()).deudaConAval()).isNull();
        assertThat(cobranza.reembolsarAvalPorAdelantado(e.ana().id(), null).esOk()).isFalse();
    }

    @Test
    void pagoManualYPagoAnticipadoTotal() {
        var e = prestamoConAval();
        leCompran(e.ana(), "500");
        var ref = UUID.randomUUID().toString();
        ok(pagos.pagarCuotas(e.ana().id(), ref));
        ok(pagos.pagarCuotas(e.ana().id(), ref));
        assertThat(pagos(e.prestamoId(), "DEUDOR")).isEqualTo(1);
        assertThat(prestamo(e.ana().id()).cuotas().getFirst().getEstado()).isEqualTo("PAGADA");

        var vista = ok(pagos.prepararAnticipado(e.ana().id()));
        ok(pagos.pagarAnticipado(e.ana().id(), ModalidadPago.TOTAL, Dinero.CERO, vista.referencia()));

        assertThat(consultar.panel(e.ana().id()).prestamo()).isNull();
        assertThat(jdbc.queryForObject("select modalidad from credito.pago where prestamo_id = ? and tipo = 'CUOTA'",
                String.class, e.prestamoId())).isNull();
        assertThat(jdbc.queryForObject("select modalidad from credito.pago where prestamo_id = ? and tipo = 'ANTICIPADO'",
                String.class, e.prestamoId())).isEqualTo("TOTAL");
        assertThat(jdbc.queryForObject("select estado from credito.prestamo where id = ?", String.class, e.prestamoId()))
                .isEqualTo("PAGADO");
        assertThat(jdbc.queryForObject("""
                select a.estado from credito.aval a join credito.prestamo p on p.oferta_id = a.oferta_id
                where p.id = ? and a.estado in ('LIBERADO', 'ACEPTADO')""", String.class, e.prestamoId()))
                .isEqualTo("LIBERADO");
        assertThat(apartado(e.ana().id())).isEqualByComparingTo("0");
        assertThat(consultar.panel(e.luis().id()).garantias()).isEmpty();
        assertThat(billetera.porcentajeRetenido(e.ana().id())).isEmpty();
    }

    @Test
    void pagoAnticipadoParcialReprogramaElCronograma() {
        var e = prestamoConAval();
        var antes = prestamo(e.ana().id());
        var vista = ok(pagos.prepararAnticipado(e.ana().id()));
        ok(pagos.pagarAnticipado(e.ana().id(), ModalidadPago.REDUCIR_PLAZO, Dinero.de("300"), vista.referencia()));
        var despues = prestamo(e.ana().id());
        assertThat(despues.capitalPendiente()).isEqualTo(antes.capitalPendiente().restar(Dinero.de("300")));
        assertThat(despues.cuotas().stream().filter(c -> c.getEstado().equals("ANULADA")).count()).isGreaterThan(0);
        assertThat(jdbc.queryForObject("select modalidad from credito.pago where prestamo_id = ? and tipo = 'ANTICIPADO'",
                String.class, e.prestamoId())).isEqualTo("REDUCIR_PLAZO");
    }

    @Test
    void revocarElCargoAutomatico() {
        var e = prestamoConAval();
        leCompran(e.ana(), "500");
        assertThat(apartado(e.ana().id())).isEqualByComparingTo("25.00");

        assertThat(ok(pagos.revocarCargo(e.ana().id()))).isEqualTo(Dinero.de("25"));
        assertThat(apartado(e.ana().id())).isEqualByComparingTo("0");
        assertThat(billetera.porcentajeRetenido(e.ana().id())).isEmpty();
        leCompran(e.ana(), "500");
        assertThat(apartado(e.ana().id())).isEqualByComparingTo("0");

        cobranza.ejecutarCobroDiario(vencimiento(e.ana().id(), 1));
        assertThat(prestamo(e.ana().id()).estado()).isEqualTo("EN_MORA");
        assertThat(pagos(e.prestamoId(), "DEUDOR")).isZero();
    }

    @Test
    void laTareaDiariaVenceInvitacionesYOfertas() {
        var ana = datos.cliente('0');
        datos.conHistoriaDeCobros(ana.id());
        var r = ok(originacion.solicitar(ana.id(), Dinero.de("1000"), 8, Destino.OTRO, true));
        ok(avales.designar(ana.id(), r.ofertaId(), datos.cliente('5').celular()));
        jdbc.update("update credito.aval set fecha_invitacion = now() - interval '49 hours' where oferta_id = ?", r.ofertaId());
        jdbc.update("update credito.oferta set fecha = now() - interval '9 days', vigente_hasta = current_date - 2 where id = ?",
                r.ofertaId());

        var resumen = cobranza.ejecutarCobroDiario(LocalDate.now(clock));
        assertThat(resumen.ofertasActualizadas()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("select estado from credito.aval where oferta_id = ?", String.class, r.ofertaId()))
                .isEqualTo("RECHAZADO");
        assertThat(jdbc.queryForObject("select estado from credito.oferta where id = ?", String.class, r.ofertaId()))
                .isEqualTo("VENCIDA");
    }
}
