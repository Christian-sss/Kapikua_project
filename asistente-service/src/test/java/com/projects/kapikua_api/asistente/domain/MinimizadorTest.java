package com.projects.kapikua_api.asistente.domain;

import com.projects.kapikua_api.asistente.domain.service.Minimizador;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MinimizadorTest {
    @Test
    void enmascaraDniCelularCuentasYCorreos() {
        assertThat(Minimizador.enmascarar("mi dni 45678912")).isEqualTo("mi dni [número]");
        assertThat(Minimizador.enmascarar("al 987654321 ya")).isEqualTo("al [número] ya");
        assertThat(Minimizador.enmascarar("al 987 654 321")).isEqualTo("al [número]");
        assertThat(Minimizador.enmascarar("al 987-654-321")).isEqualTo("al [número]");
        assertThat(Minimizador.enmascarar("cuenta 00219300123456789012")).isEqualTo("cuenta [número]");
        assertThat(Minimizador.enmascarar("escríbeme a Ana.P+k@mail.example.pe")).isEqualTo("escríbeme a [correo]");
    }

    @Test
    void dejaIntactosMontosYCuotas() {
        assertThat(Minimizador.enmascarar("transfiere S/ 1,250.50 en 8 cuotas")).isEqualTo("transfiere S/ 1,250.50 en 8 cuotas");
        assertThat(Minimizador.enmascarar("prestamo de 99999 soles")).isEqualTo("prestamo de 99999 soles");
        assertThat(Minimizador.enmascarar("2000 en 12 semanas")).isEqualTo("2000 en 12 semanas");
        assertThat(Minimizador.enmascarar(null)).isNull();
        assertThat(Minimizador.enmascarar("")).isEmpty();
    }
}
