package com.projects.kapikua_api.asistente.domain;

import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Conservacion;
import com.projects.kapikua_api.asistente.domain.model.Conversacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.asistente.domain.model.RolMensaje;
import com.projects.kapikua_api.asistente.domain.model.TextoDelCliente;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModeloDelAsistenteTest {
    private static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-09T10:00:00-05:00");

    @Test
    void textoDelClienteSeLimpiaYSeAcota() {
        assertThat(TextoDelCliente.validar("  hola \t  qué tal\n ")).isEqualTo(Result.ok("hola qué tal"));
        assertThat(TextoDelCliente.validar("x".repeat(TextoDelCliente.LONGITUD_MAXIMA))).isInstanceOf(Result.Ok.class);

        for (var malo : new String[]{null, "", "   ", "\n\t"}) {
            assertThat(TextoDelCliente.validar(malo)).isInstanceOfSatisfying(Result.Err.class,
                    e -> assertThat(e.error()).isInstanceOf(ErrorAsistente.MensajeInvalido.class));
        }
        assertThat(TextoDelCliente.validar("x".repeat(TextoDelCliente.LONGITUD_MAXIMA + 1)))
                .isInstanceOfSatisfying(Result.Err.class, e -> assertThat(e.error().mensaje()).contains("muy largo"));
    }

    @Test
    void mensajeExigeRolTextoYFecha() {
        var m = Mensaje.delCliente("Hola", AHORA);
        assertThat(m.rol()).isEqualTo(RolMensaje.CLIENTE);
        assertThat(m.esDelCliente()).isTrue();
        assertThat(Mensaje.delAsistente("Hola", AHORA).esDelCliente()).isFalse();

        assertThatThrownBy(() -> new Mensaje(null, "x", AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Mensaje.delCliente(" ", AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Mensaje.delCliente(null, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Mensaje.delCliente("x", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void conservacionCalculaDesdeCuandoVale() {
        assertThat(new Conservacion(90).vigenteDesde(AHORA)).isEqualTo(AHORA.minusDays(90));
        assertThatThrownBy(() -> new Conservacion(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void conversacionSabeDeQuienEs() {
        var c = new Conversacion(1L, new UsuarioId(7L), AHORA, AHORA);
        assertThat(c.esDe(new UsuarioId(7L))).isTrue();
        assertThat(c.esDe(new UsuarioId(8L))).isFalse();
        assertThatThrownBy(() -> new Conversacion(null, new UsuarioId(7L), AHORA, AHORA))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Conversacion(1L, null, AHORA, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Conversacion(1L, new UsuarioId(7L), null, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Conversacion(1L, new UsuarioId(7L), AHORA, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cadaErrorTieneCodigoYMensajeParaElCliente() {
        var errores = new ErrorAsistente[]{
                new ErrorAsistente.ConsentimientoRequerido(), new ErrorAsistente.LimiteDiarioAlcanzado(30),
                new ErrorAsistente.ModeloNoDisponible(), new ErrorAsistente.ConsentimientoNoVerificable(),
                new ErrorAsistente.MensajeInvalido("Escribe tu mensaje."), new ErrorAsistente.ConversacionNoEncontrada()};
        for (var e : errores) {
            assertThat(e.codigo()).isNotBlank();
            assertThat(e.mensaje()).isNotBlank();
        }
        assertThat(new ErrorAsistente.LimiteDiarioAlcanzado(30).mensaje()).contains("30");
        assertThat(new ErrorAsistente.ModeloNoDisponible().mensaje()).contains("pantallas de Kapikua");
    }
}
