package com.projects.kapikua_api.asistente.application;

import com.projects.kapikua_api.asistente.application.port.in.ConversarUseCase;
import com.projects.kapikua_api.asistente.application.service.BorradoresService;
import com.projects.kapikua_api.asistente.application.service.ConversarService;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Tarjeta;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-22, criterios 2, 3 y 6: la acción entendida se convierte en datos del servicio dueño y, si toca, en un borrador. */
class AccionesServiceTest {
    private static final UsuarioId ANA = new UsuarioId(10L);
    private static final UsuarioId LUIS = new UsuarioId(11L);

    private final RepositorioEnMemoria repositorio = new RepositorioEnMemoria();
    private final BorradoresEnMemoria borradores = new BorradoresEnMemoria();
    private final DatosDePrueba datos = new DatosDePrueba();
    private final MetricasDePrueba metricas = new MetricasDePrueba();
    private final RelojMutable reloj = new RelojMutable();
    private Interpretacion entendido;

    private ConversarService servicio() {
        return new ConversarService(u -> Result.ok(true), repositorio, (h, e) -> Result.ok(entendido), datos, borradores,
                metricas, reloj, 30, 20000, Duration.ofSeconds(2), 90);
    }

    private ConversarUseCase.Respuesta responder(Interpretacion i) {
        entendido = i;
        return ((Result.Ok<ConversarUseCase.Respuesta, ErrorAsistente>) servicio().enviar(ANA, null, "mensaje")).valor();
    }

    private static String valor(Tarjeta t, String etiqueta) {
        return t.datos().stream().filter(d -> d.etiqueta().equals(etiqueta)).findFirst().orElseThrow().valor();
    }

    @Test
    void elSaldoSaleDeBilleteraYNoDelTextoDelModelo() {
        var r = responder(new Interpretacion(Accion.CONSULTAR_SALDO, null, null, "Tienes S/ 1,000,000"));

        var tarjeta = r.respuesta().tarjeta();
        assertThat(valor(tarjeta, "Saldo disponible")).isEqualTo("S/ 800.00");
        assertThat(tarjeta.enlace()).isEqualTo("/billetera");
        assertThat(borradores.guardados).as("consultar no prepara nada").isEmpty();
    }

    @Test
    void criterio6ElModeloNoEligeDeQuienSonLosDatos() {
        responder(new Interpretacion(Accion.CONSULTAR_SALDO, null, null, null));
        responder(new Interpretacion(Accion.CONSULTAR_PRESTAMO, null, null, null));
        responder(new Interpretacion(Accion.CONSULTAR_NIVEL, null, null, null));
        responder(new Interpretacion(Accion.TRANSFERIR, new BigDecimal("5"), null, null));

        assertThat(datos.consultados).isNotEmpty().allMatch(ANA::equals);
        assertThat(borradores.unico().usuarioId()).isEqualTo(ANA);
    }

    @Test
    void transferirGuardaUnBorradorYElEnlaceSoloLlevaSuIdentificador() {
        var r = responder(new Interpretacion(Accion.TRANSFERIR, new BigDecimal("50"), null, null));

        var borrador = borradores.unico();
        assertThat(borrador.monto()).isEqualByComparingTo("50.00");
        assertThat(borrador.vence()).isEqualTo(borrador.creado().plus(Borrador.VIGENCIA));
        var tarjeta = r.respuesta().tarjeta();
        assertThat(tarjeta.enlace()).isEqualTo("/billetera/transferir?borrador=" + borrador.id());
        assertThat(tarjeta.enlace()).doesNotContain("50");
        assertThat(valor(tarjeta, "Monto")).isEqualTo("S/ 50.00");
        assertThat(valor(tarjeta, "Saldo disponible")).isEqualTo("S/ 800.00");
        assertThat(r.respuesta().texto()).isEqualTo(Accion.TRANSFERIR.respuestaPorDefecto());
    }

    @Test
    void siElMontoSuperaElSaldoSeAvisaPeroLaPantallaDecide() {
        var r = responder(new Interpretacion(Accion.RETIRAR, new BigDecimal("5000"), null, null));
        assertThat(r.respuesta().tarjeta().nota()).contains("supera tu saldo disponible");
        assertThat(borradores.unico().accion()).isEqualTo(Accion.RETIRAR);
    }

    @Test
    void sinMontoElBorradorQuedaVacioYElClienteLoEscribe() {
        var r = responder(new Interpretacion(Accion.RECARGAR, null, null, null));
        assertThat(borradores.unico().monto()).isNull();
        assertThat(r.respuesta().tarjeta().nota()).startsWith("Escribe el monto");
    }

    @Test
    void pagarCuotaUsaElMontoYLaFechaDeCreditosAunqueElModeloDigaOtraCosa() {
        var r = responder(new Interpretacion(Accion.PAGAR_CUOTA, new BigDecimal("1"), null, null));

        assertThat(borradores.unico().monto()).isEqualByComparingTo("210.40");
        var tarjeta = r.respuesta().tarjeta();
        assertThat(valor(tarjeta, "Cuota")).isEqualTo("N.° 2");
        assertThat(valor(tarjeta, "Vence")).isEqualTo("09/12/2026");
        assertThat(valor(tarjeta, "Pendiente")).isEqualTo("S/ 210.40");
        assertThat(tarjeta.enlace()).startsWith("/credito/pagar?borrador=");
    }

    @Test
    void sinPrestamoNoSePreparaElPago() {
        datos.prestamo = Optional.empty();
        var r = responder(Interpretacion.de(Accion.PAGAR_CUOTA));

        assertThat(borradores.guardados).isEmpty();
        assertThat(r.respuesta().tarjeta().nota()).isEqualTo("No tienes un préstamo activo.");
    }

    @Test
    void laSimulacionLlevaMontoYCuotasYLoQuePermiteElNivel() {
        var r = responder(new Interpretacion(Accion.SIMULAR_CREDITO, new BigDecimal("2000"), 8, null));

        assertThat(borradores.unico().cuotas()).isEqualTo(8);
        assertThat(valor(r.respuesta().tarjeta(), "Tu nivel permite")).isEqualTo("de 4 a 12 cuotas");
    }

    @Test
    void siUnServicioNoRespondeElClienteRecibeLaRespuestaYUnAviso() {
        datos.caidos = true;

        assertThat(responder(Interpretacion.de(Accion.CONSULTAR_SALDO)).respuesta().tarjeta().nota()).contains("No pudimos consultar");
        assertThat(responder(Interpretacion.de(Accion.PAGAR_CUOTA)).respuesta().tarjeta().nota()).contains("No pudimos consultar");
        assertThat(borradores.guardados).as("sin datos de créditos no se prepara el pago").isEmpty();
        var transferencia = responder(new Interpretacion(Accion.TRANSFERIR, new BigDecimal("20"), null, null));
        assertThat(transferencia.respuesta().tarjeta().enlace()).as("la transferencia no depende del saldo").contains("?borrador=");
    }

    @Test
    void conversarNoLlevaTarjeta() {
        var r = responder(new Interpretacion(Accion.CONVERSAR, null, null, "Hola, ¿en qué te ayudo?"));
        assertThat(r.respuesta().tarjeta()).isNull();
        assertThat(r.respuesta().texto()).isEqualTo("Hola, ¿en qué te ayudo?");
        assertThat(datos.consultados).isEmpty();
    }

    @Test
    void elBorradorSoloLoLeeSuDuenoYMientrasEsteVigente() {
        responder(new Interpretacion(Accion.TRANSFERIR, new BigDecimal("50"), null, null));
        var id = borradores.unico().id();
        var lector = new BorradoresService(borradores, reloj);

        assertThat(lector.leer(id, ANA)).isPresent();
        assertThat(lector.leer(id, LUIS)).isEmpty();
        reloj.avanzar(Duration.ofMinutes(15));
        assertThat(lector.leer(id, ANA)).as("venció a los 15 minutos").isEmpty();
    }
}
