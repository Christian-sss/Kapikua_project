package com.projects.kapikua_api.asistente.infrastructure.adapter.out.modelo;

import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-22, criterios 2 y 11: el simulado reconoce la acción de las frases de referencia. */
class ModeloLenguajeSimuladoTest {
    static final double ACIERTO_MINIMO = 0.90;
    private static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-09T10:00:00-05:00");

    private final ModeloLenguajeSimulado modelo = new ModeloLenguajeSimulado();

    record Frase(String texto, Accion esperada) {}

    static List<Frase> frasesDeReferencia() throws Exception {
        var frases = new ArrayList<Frase>();
        try (var lector = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                ModeloLenguajeSimuladoTest.class.getResourceAsStream("/frases-de-referencia.csv")), StandardCharsets.UTF_8))) {
            String linea;
            while ((linea = lector.readLine()) != null) {
                if (linea.isBlank() || linea.startsWith("#")) continue;
                var partes = linea.split(";");
                frases.add(new Frase(partes[0], Accion.valueOf(partes[1].strip())));
            }
        }
        return frases;
    }

    private Interpretacion interpretar(String texto) {
        var r = modelo.interpretar(List.of(Mensaje.delCliente(texto, AHORA)), Duration.ofSeconds(1));
        return ((Result.Ok<Interpretacion, ?>) r).valor();
    }

    @Test
    void reconoceLaAccionDeLasFrasesDeReferencia() throws Exception {
        var frases = frasesDeReferencia();
        var fallos = new ArrayList<String>();
        for (var f : frases) {
            var obtenida = interpretar(f.texto()).accion();
            if (obtenida != f.esperada()) fallos.add(f.texto() + " → " + obtenida + " (esperada " + f.esperada() + ")");
        }
        var acierto = 1.0 - (double) fallos.size() / frases.size();
        System.out.printf("Acierto del modelo simulado: %.1f %% (%d de %d)%n", acierto * 100, frases.size() - fallos.size(), frases.size());
        fallos.forEach(f -> System.out.println("  " + f));

        assertThat(frases).hasSizeGreaterThanOrEqualTo(30);
        for (var a : Accion.values()) assertThat(frases).as("cubre " + a).anyMatch(f -> f.esperada() == a);
        assertThat(acierto).as(String.join("\n", fallos)).isGreaterThanOrEqualTo(ACIERTO_MINIMO);
    }

    @Test
    void sacaElMontoYLasCuotasPeroNoElNumeroDeOtroUsuarioNiUnCelular() {
        assertThat(interpretar("Quiero transferir S/ 1,250.50").monto()).isEqualByComparingTo("1250.50");
        assertThat(interpretar("envía 20,5 a Rosa").monto()).isEqualByComparingTo("20.50");
        var simulacion = interpretar("Necesito un préstamo de 2000 en 8 cuotas");
        assertThat(simulacion.monto()).isEqualByComparingTo("2000");
        assertThat(simulacion.cuotas()).isEqualTo(8);
        assertThat(interpretar("Muéstrame la billetera del usuario 5").monto()).isNull();
        assertThat(interpretar("transfiere 30 al 987654321").monto()).isEqualByComparingTo("30");
        assertThat(interpretar("transfiere al 987654321").monto()).isNull();
        assertThat(interpretar("hola").monto()).isNull();
        assertThat(interpretar("simula 12 semanas").cuotas()).isEqualTo(12);
    }

    @Test
    void usaElUltimoMensajeDelCliente() {
        var historial = List.of(Mensaje.delCliente("quiero transferir", AHORA), Mensaje.delAsistente("Listo", AHORA),
                Mensaje.delCliente("mejor dime mi saldo", AHORA));
        var r = (Result.Ok<Interpretacion, ?>) modelo.interpretar(historial, Duration.ofSeconds(1));
        assertThat(r.valor().accion()).isEqualTo(Accion.CONSULTAR_SALDO);
        var vacio = (Result.Ok<Interpretacion, ?>) modelo.interpretar(List.of(), Duration.ofSeconds(1));
        assertThat(vacio.valor().accion()).isEqualTo(Accion.CONVERSAR);
        assertThat(ModeloLenguajeSimulado.monto("1.5")).isEqualTo(new BigDecimal("1.5"));
    }
}
