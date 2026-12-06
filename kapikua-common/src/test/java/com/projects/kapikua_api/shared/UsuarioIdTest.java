package com.projects.kapikua_api.shared;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UsuarioIdTest {
    @Test
    void aceptaUnValorPositivo() {
        assertThat(new UsuarioId(7L).valor()).isEqualTo(7L);
    }

    @Test
    void rechazaNuloCeroONegativo() {
        assertThatThrownBy(() -> new UsuarioId(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UsuarioId(0L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UsuarioId(-1L)).isInstanceOf(IllegalArgumentException.class);
    }
}
