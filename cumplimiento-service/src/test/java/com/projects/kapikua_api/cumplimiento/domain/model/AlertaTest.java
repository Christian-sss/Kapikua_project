package com.projects.kapikua_api.cumplimiento.domain.model;

import com.projects.kapikua_api.cumplimiento.domain.error.ErrorCumplimiento;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static com.projects.kapikua_api.cumplimiento.domain.model.ReclamoYAlertaTest.ADMIN;
import static com.projects.kapikua_api.cumplimiento.domain.model.ReclamoYAlertaTest.error;
import static com.projects.kapikua_api.cumplimiento.domain.model.ReclamoYAlertaTest.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/** Cómo nace una alerta, cuándo se trunca su detalle y qué comentario exige la revisión del Administrador. */
class AlertaTest {
    private static final OffsetDateTime FECHA = OffsetDateTime.of(2026, 12, 8, 9, 30, 0, 0, ZoneOffset.ofHours(-5));

    private static Alerta pendiente() {
        return Alerta.nueva(5L, 77L, ReglaAlerta.FRACCIONAMIENTO, "Tres pagos seguidos", FECHA);
    }

    @Test
    void unaAlertaDeOperacionSeIdentificaPorSuTransaccionYNaceEnPendiente() {
        var a = pendiente();

        assertThat(a.getId()).isNull();
        assertThat(a.getBilleteraId()).isEqualTo(5L);
        assertThat(a.getTransaccionId()).isEqualTo(77L);
        assertThat(a.getReferencia()).isEqualTo("TX-77");
        assertThat(a.getRegla()).isEqualTo(ReglaAlerta.FRACCIONAMIENTO);
        assertThat(a.getDetalle()).isEqualTo("Tres pagos seguidos");
        assertThat(a.getFecha()).isEqualTo(FECHA);
        assertThat(a.getEstado()).isEqualTo(EstadoAlerta.PENDIENTE);
        assertThat(a.estaPendiente()).isTrue();
        assertThat(a.getComentario()).isNull();
        assertThat(a.getRevisadoPor()).isNull();
        assertThat(a.getFechaRevision()).isNull();
    }

    @Test
    void sinBilleteraOSinTransaccionNoSePuedeCrearLaAlertaDeOperacion() {
        assertThatNullPointerException().isThrownBy(() -> Alerta.nueva(5L, null, ReglaAlerta.CERCA_DEL_TOPE, "d", FECHA));
        assertThatNullPointerException().isThrownBy(() -> Alerta.nueva(null, 77L, ReglaAlerta.CERCA_DEL_TOPE, "d", FECHA));
        assertThatNullPointerException().isThrownBy(() -> Alerta.nueva(5L, 77L, ReglaAlerta.CERCA_DEL_TOPE, null, FECHA));
    }

    @Test
    void laDiferenciaDeConciliacionSeIdentificaPorSuReferenciaYNoTieneTransaccion() {
        var a = Alerta.diferenciaConciliacion(9L, "REC-123", "El banco confirmó otro monto", FECHA);

        assertThat(a.getReferencia()).isEqualTo("REC-123");
        assertThat(a.getRegla()).isEqualTo(ReglaAlerta.CONCILIACION);
        assertThat(a.getTransaccionId()).isNull();
        assertThat(a.getEstado()).isEqualTo(EstadoAlerta.PENDIENTE);
        assertThat(a.getDetalle()).isEqualTo("El banco confirmó otro monto");
    }

    @Test
    void elDetalleDeLaConciliacionSeRecortaA500CaracteresConPuntosSuspensivos() {
        var justo = "d".repeat(500);
        var largo = "d".repeat(501);

        assertThat(Alerta.diferenciaConciliacion(9L, "R-1", justo, FECHA).getDetalle()).isEqualTo(justo);
        var recortado = Alerta.diferenciaConciliacion(9L, "R-2", largo, FECHA).getDetalle();
        assertThat(recortado).hasSize(500).endsWith("...").startsWith("d".repeat(497));
    }

    @Test
    void reconstituirDevuelveLaAlertaTalComoEstabaGuardada() {
        var revisada = Alerta.reconstituir(3L, 5L, null, "REC-9", ReglaAlerta.CONCILIACION, "detalle", FECHA,
                EstadoAlerta.ESCALADA, "Se escaló a la SBS", ADMIN, FECHA.plusHours(2));

        assertThat(revisada.getId()).isEqualTo(3L);
        assertThat(revisada.getEstado()).isEqualTo(EstadoAlerta.ESCALADA);
        assertThat(revisada.estaPendiente()).isFalse();
        assertThat(revisada.getComentario()).isEqualTo("Se escaló a la SBS");
        assertThat(revisada.getRevisadoPor()).isEqualTo(ADMIN);
        assertThat(revisada.getFechaRevision()).isEqualTo(FECHA.plusHours(2));
    }

    @Test
    void revisarGuardaLaDecisionElComentarioSinEspaciosYQuienLaTomo() {
        var a = pendiente();
        var cuando = FECHA.plusDays(1);

        ok(a.revisar(EstadoAlerta.ESCALADA, "   Origen de fondos no claro   ", ADMIN, cuando));

        assertThat(a.getEstado()).isEqualTo(EstadoAlerta.ESCALADA);
        assertThat(a.estaPendiente()).isFalse();
        assertThat(a.getComentario()).isEqualTo("Origen de fondos no claro");
        assertThat(a.getRevisadoPor()).isEqualTo(ADMIN);
        assertThat(a.getFechaRevision()).isEqualTo(cuando);
    }

    @Test
    void elComentarioDebeTenerDe5A255CaracteresYUnaDecisionValida() {
        var a = pendiente();
        assertThat(error(a.revisar(EstadoAlerta.DESCARTADA, null, ADMIN, FECHA))).isInstanceOf(ErrorCumplimiento.ComentarioInvalido.class);
        assertThat(error(a.revisar(EstadoAlerta.DESCARTADA, "    ", ADMIN, FECHA))).isInstanceOf(ErrorCumplimiento.ComentarioInvalido.class);
        assertThat(error(a.revisar(EstadoAlerta.DESCARTADA, "1234", ADMIN, FECHA))).isInstanceOf(ErrorCumplimiento.ComentarioInvalido.class);
        assertThat(error(a.revisar(EstadoAlerta.DESCARTADA, "c".repeat(256), ADMIN, FECHA))).isInstanceOf(ErrorCumplimiento.ComentarioInvalido.class);
        assertThat(error(a.revisar(null, "Comentario válido", ADMIN, FECHA))).isInstanceOf(ErrorCumplimiento.DecisionInvalida.class);
        assertThat(a.estaPendiente()).as("un intento rechazado no cambia la alerta").isTrue();
        assertThat(a.getComentario()).isNull();

        ok(a.revisar(EstadoAlerta.DESCARTADA, "12345", ADMIN, FECHA));
        var otra = pendiente();
        ok(otra.revisar(EstadoAlerta.ESCALADA, "c".repeat(255), ADMIN, FECHA));
        assertThat(otra.getComentario()).hasSize(255);
    }

    @Test
    void unaAlertaYaRevisadaNoAceptaOtraDecisionAunqueSeaLaMisma() {
        var a = pendiente();
        ok(a.revisar(EstadoAlerta.ESCALADA, "Se escala por monto", ADMIN, FECHA));

        assertThat(error(a.revisar(EstadoAlerta.ESCALADA, "Se escala por monto", new UsuarioId(2L), FECHA.plusDays(1))))
                .isInstanceOf(ErrorCumplimiento.AlertaYaRevisada.class);
        assertThat(a.getRevisadoPor()).isEqualTo(ADMIN);
        assertThat(a.getFechaRevision()).isEqualTo(FECHA);
    }
}
