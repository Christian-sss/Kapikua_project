package com.projects.kapikua_api.cumplimiento.domain.model;

import com.projects.kapikua_api.cumplimiento.domain.error.ErrorCumplimiento;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static com.projects.kapikua_api.cumplimiento.domain.model.ReclamoYAlertaTest.ADMIN;
import static com.projects.kapikua_api.cumplimiento.domain.model.ReclamoYAlertaTest.ANA;
import static com.projects.kapikua_api.cumplimiento.domain.model.ReclamoYAlertaTest.LUNES;
import static com.projects.kapikua_api.cumplimiento.domain.model.ReclamoYAlertaTest.error;
import static com.projects.kapikua_api.cumplimiento.domain.model.ReclamoYAlertaTest.ok;
import static org.assertj.core.api.Assertions.assertThat;

/** Los límites de texto del reclamo, su prórroga y cuándo se considera fuera de plazo. */
class ReclamoTest {
    private static Reclamo nuevo() {
        return ok(Reclamo.registrar(ANA, MotivoReclamo.CREDITO, "No entiendo el cronograma de mi crédito", null, LUNES));
    }

    @Test
    void unReclamoNuevoNaceRegistradoSinCodigoNiRespuesta() {
        var r = nuevo();

        assertThat(r.getId()).isNull();
        assertThat(r.getCodigo()).isNull();
        assertThat(r.getUsuarioId()).isEqualTo(ANA);
        assertThat(r.getMotivo()).isEqualTo(MotivoReclamo.CREDITO);
        assertThat(r.getFechaRegistro()).isEqualTo(LUNES);
        assertThat(r.getEstado()).isEqualTo(EstadoReclamo.REGISTRADO);
        assertThat(r.estaPendiente()).isTrue();
        assertThat(r.getProrroga()).isNull();
        assertThat(r.getRespuesta()).isNull();
        assertThat(r.getRespondidoPor()).isNull();
        assertThat(r.getFechaRespuesta()).isNull();
        assertThat(Reclamo.PLAZO_DIAS_HABILES).isEqualTo(15);
        assertThat(Reclamo.DIAS_ALERTA_PLAZO).isEqualTo(3);
    }

    @Test
    void elDetalleAdmiteDe10A500CaracteresContandoElPrefijoDeLaOperacion() {
        assertThat(error(Reclamo.registrar(ANA, MotivoReclamo.OTRO, null, null, LUNES)))
                .isInstanceOf(ErrorCumplimiento.DetalleInvalido.class);
        ok(Reclamo.registrar(ANA, MotivoReclamo.OTRO, "1234567890", null, LUNES));
        ok(Reclamo.registrar(ANA, MotivoReclamo.OTRO, "x".repeat(500), null, LUNES));

        var prefijo = "Operación N° 123: ";
        var margen = 500 - prefijo.length();
        ok(Reclamo.registrar(ANA, MotivoReclamo.OPERACION, "x".repeat(margen), 123L, LUNES));
        var rechazo = error(Reclamo.registrar(ANA, MotivoReclamo.OPERACION, "x".repeat(margen + 1), 123L, LUNES));
        assertThat(rechazo).isEqualTo(new ErrorCumplimiento.DetalleInvalido(margen));
        assertThat(rechazo.mensaje()).isEqualTo("Describe el problema en 10 a " + margen + " caracteres.");
    }

    @Test
    void reconstituirDevuelveElReclamoTalComoEstabaGuardado() {
        var limite = LocalDate.of(2026, 12, 1);
        var respuesta = LUNES.plusDays(3);
        var r = Reclamo.reconstituir(4L, "R-2026-000004", ANA, MotivoReclamo.COBRO, "Detalle del reclamo", LUNES, limite,
                EstadoReclamo.ATENDIDO, "Esperamos a la entidad", "Ya se devolvió el cobro", ADMIN, respuesta);

        assertThat(r.getId()).isEqualTo(4L);
        assertThat(r.getCodigo()).isEqualTo("R-2026-000004");
        assertThat(r.getDetalle()).isEqualTo("Detalle del reclamo");
        assertThat(r.getFechaLimite()).isEqualTo(limite);
        assertThat(r.getProrroga()).isEqualTo("Esperamos a la entidad");
        assertThat(r.getRespuesta()).isEqualTo("Ya se devolvió el cobro");
        assertThat(r.getRespondidoPor()).isEqualTo(ADMIN);
        assertThat(r.getFechaRespuesta()).isEqualTo(respuesta);
        assertThat(r.estaPendiente()).isFalse();
    }

    @Test
    void laRespuestaAdmiteDe10A500CaracteresYSeGuardaSinEspacios() {
        var r = nuevo();
        assertThat(error(r.responder(null, ADMIN, LUNES))).isInstanceOf(ErrorCumplimiento.RespuestaInvalida.class);
        assertThat(error(r.responder("123456789", ADMIN, LUNES))).isInstanceOf(ErrorCumplimiento.RespuestaInvalida.class);
        assertThat(error(r.responder("x".repeat(501), ADMIN, LUNES))).isInstanceOf(ErrorCumplimiento.RespuestaInvalida.class);
        assertThat(r.estaPendiente()).as("las respuestas rechazadas no lo atienden").isTrue();

        var cuando = LUNES.plusDays(4);
        ok(r.responder("   1234567890   ", ADMIN, cuando));
        assertThat(r.getRespuesta()).isEqualTo("1234567890");
        assertThat(r.getRespondidoPor()).isEqualTo(ADMIN);
        assertThat(r.getFechaRespuesta()).isEqualTo(cuando);
        assertThat(r.getEstado()).isEqualTo(EstadoReclamo.ATENDIDO);
    }

    @Test
    void laJustificacionDeLaProrrogaAdmiteDe10A255CaracteresYNoCambiaElPlazoSiSeRechaza() {
        var r = nuevo();
        var limite = r.getFechaLimite();

        assertThat(error(r.prorrogar(null))).isInstanceOf(ErrorCumplimiento.JustificacionInvalida.class);
        assertThat(error(r.prorrogar("123456789"))).isInstanceOf(ErrorCumplimiento.JustificacionInvalida.class);
        assertThat(error(r.prorrogar("j".repeat(256)))).isInstanceOf(ErrorCumplimiento.JustificacionInvalida.class);
        assertThat(r.getProrroga()).isNull();
        assertThat(r.getFechaLimite()).isEqualTo(limite);

        ok(r.prorrogar("   1234567890   "));
        assertThat(r.getProrroga()).isEqualTo("1234567890");
        assertThat(r.getFechaLimite()).isAfter(limite);
    }

    @Test
    void soloUnReclamoPendienteEstaCercaDelLimiteOFueraDePlazo() {
        var r = nuevo();
        var despuesDelLimite = r.getFechaLimite().plusDays(1);
        assertThat(r.fueraDePlazo(r.getFechaLimite())).as("el último día todavía está a tiempo").isFalse();
        assertThat(r.fueraDePlazo(despuesDelLimite)).isTrue();
        assertThat(r.cercaDelLimite(despuesDelLimite)).isTrue();

        ok(r.responder("Se resolvió y se avisó al cliente", ADMIN, LUNES.plusDays(1)));
        assertThat(r.fueraDePlazo(despuesDelLimite)).as("atendido ya no vence").isFalse();
        assertThat(r.cercaDelLimite(despuesDelLimite)).isFalse();
    }

    @Test
    void elUsuarioYElMotivoSonObligatorios() {
        org.assertj.core.api.Assertions.assertThatNullPointerException()
                .isThrownBy(() -> Reclamo.registrar(null, MotivoReclamo.OTRO, "Un reclamo cualquiera", null, LUNES));
        var otro = new UsuarioId(99L);
        assertThat(ok(Reclamo.registrar(otro, MotivoReclamo.OTRO, "Un reclamo cualquiera", null,
                OffsetDateTime.of(2026, 11, 9, 8, 0, 0, 0, ZoneOffset.UTC))).getUsuarioId()).isEqualTo(otro);
    }
}
