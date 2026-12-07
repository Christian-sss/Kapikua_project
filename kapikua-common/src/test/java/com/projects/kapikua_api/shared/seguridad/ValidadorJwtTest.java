package com.projects.kapikua_api.shared.seguridad;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.projects.kapikua_api.shared.seguridad.TokensDePrueba.RELOJ;
import static com.projects.kapikua_api.shared.seguridad.TokensDePrueba.SECRETO;
import static com.projects.kapikua_api.shared.seguridad.TokensDePrueba.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValidadorJwtTest {
    private final ValidadorJwt validador = new ValidadorJwt(SECRETO, RELOJ);

    @Test
    void aceptaUnTokenVigenteFirmadoConLaMismaClave() {
        var sesion = validador.validar(token(SECRETO, 42, "CLIENTE", Duration.ofMinutes(15)));
        assertThat(sesion).isPresent();
        assertThat(sesion.get().usuarioId().valor()).isEqualTo(42L);
        assertThat(sesion.get().rol()).isEqualTo("CLIENTE");
    }

    @Test
    void losNombresSonOpcionalesYSeLeenSiVienenEnElToken() {
        assertThat(validador.validar(token(SECRETO, 1, "CLIENTE", "Ana Quispe", Duration.ofMinutes(15))).orElseThrow().nombres())
                .isEqualTo("Ana Quispe");
        assertThat(validador.validar(token(SECRETO, 1, "CLIENTE", Duration.ofMinutes(15))).orElseThrow().nombres()).isEmpty();
    }

    @Test
    void rechazaTokenVencidoFirmaAjenaOBasura() {
        assertThat(validador.validar(token(SECRETO, 1, "CLIENTE", Duration.ofMinutes(-1)))).isEmpty();
        assertThat(validador.validar(token("otro-secreto-distinto-de-32-caracteres-o-mas", 1, "CLIENTE",
                Duration.ofMinutes(15)))).isEmpty();
        assertThat(validador.validar("no.es.un.jwt")).isEmpty();
    }

    @Test
    void exigeUnaClaveDeAlMenos32Caracteres() {
        assertThatThrownBy(() -> new ValidadorJwt("", RELOJ)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new ValidadorJwt(null, RELOJ)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new ValidadorJwt("corta", RELOJ)).isInstanceOf(IllegalStateException.class);
    }
}
