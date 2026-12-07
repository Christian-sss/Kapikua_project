package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Result;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static com.projects.kapikua_api.credito.model.OfertasDePrueba.AHORA;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.AVAL;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.CONDICIONES;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.DEUDOR;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.FIN_VIGENCIA;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.LIMA;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.en;
import static com.projects.kapikua_api.credito.model.OfertasDePrueba.pendiente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Máquina de estados de la oferta: qué operación admite cada estado y qué rechaza. */
class OfertaTransicionesTest {

    private static ErrorCredito err(Result<?, ErrorCredito> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<?, ErrorCredito>) r).error();
    }

    private static ErrorCredito estadoInvalido(String estado) {
        return new ErrorCredito.OfertaEstadoInvalido(estado);
    }

    @Nested
    class Confirmar {
        @ParameterizedTest(name = "una oferta {0} no puede confirmarse")
        @ValueSource(strings = {"CONFIRMADA", "DENEGADA", "ACEPTADA", "VENCIDA"})
        void soloLaPendienteDeEfaPuedeConfirmarse(String estado) {
            var oferta = en(estado);

            var r = oferta.confirmar("EFA-S-2", CONDICIONES, AHORA);

            assertThat(err(r)).isEqualTo(estadoInvalido(estado));
            assertThat(oferta.getEstado()).isEqualTo(estado);
        }

        @Test
        void sinCondicionesLaRespuestaDeLaEfaEsInvalidaYSigueEsperando() {
            var oferta = pendiente();

            var r = oferta.confirmar("EFA-S-2", null, AHORA);

            assertThat(err(r)).isEqualTo(new ErrorCredito.RespuestaEfaInvalida());
            assertThat(oferta.getEstado()).isEqualTo("PENDIENTE_EFA");
            assertThat(oferta.getCondiciones()).isNull();
        }

        @ParameterizedTest(name = "el código \"{0}\" no es válido")
        @ValueSource(strings = {"", "   "})
        void unCodigoEnBlancoEsUnaRespuestaInvalida(String codigo) {
            var oferta = pendiente();

            assertThat(err(oferta.confirmar(codigo, CONDICIONES, AHORA)))
                    .isEqualTo(new ErrorCredito.RespuestaEfaInvalida());
            assertThat(oferta.getCodigoSolicitudEfa()).isNull();
        }
    }

    @Nested
    class Denegar {
        @ParameterizedTest(name = "una oferta {0} no puede denegarse")
        @ValueSource(strings = {"CONFIRMADA", "DENEGADA", "ACEPTADA", "VENCIDA"})
        void soloLaPendienteDeEfaPuedeDenegarse(String estado) {
            var oferta = en(estado);

            var r = oferta.denegar("EFA-S-2", "Otro motivo", AHORA);

            assertThat(err(r)).isEqualTo(estadoInvalido(estado));
            assertThat(oferta.getEstado()).isEqualTo(estado);
        }

        @ParameterizedTest(name = "con motivo [{0}] se usa el motivo por defecto")
        @ValueSource(strings = {"", "  "})
        void sinMotivoSeRegistraElMotivoPorDefecto(String motivo) {
            var oferta = pendiente();

            oferta.denegar("EFA-S-2", motivo, AHORA);

            assertThat(oferta.getEstado()).isEqualTo("DENEGADA");
            assertThat(oferta.getMotivoDenegacion()).isEqualTo("Denegada por la entidad aliada");
        }

        @Test
        void unMotivoNuloTambienUsaElMotivoPorDefecto() {
            var oferta = pendiente();

            oferta.denegar("EFA-S-2", null, AHORA);

            assertThat(oferta.getMotivoDenegacion()).isEqualTo("Denegada por la entidad aliada");
        }
    }

    @Nested
    class Aceptar {
        @ParameterizedTest(name = "una oferta {0} responde {1}")
        @CsvSource({
                "PENDIENTE_EFA, estado inválido",
                "DENEGADA,      estado inválido",
                "ACEPTADA,      estado inválido",
                "VENCIDA,       no vigente"
        })
        void soloLaConfirmadaPuedeAceptarse(String estado, String error) {
            var oferta = en(estado);
            var esperado = error.equals("no vigente") ? new ErrorCredito.OfertaNoVigente() : estadoInvalido(estado);

            assertThat(err(oferta.verificarAceptable(AHORA, LIMA))).isEqualTo(esperado);
            assertThat(err(oferta.aceptar(AHORA, LIMA))).isEqualTo(esperado);
            assertThat(oferta.getEstado()).isEqualTo(estado);
        }

        @Test
        void unaPendienteCuyaVigenciaTerminoSeInformaComoNoVigente() {
            var oferta = pendiente();

            assertThat(err(oferta.aceptar(FIN_VIGENCIA, LIMA))).isEqualTo(new ErrorCredito.OfertaNoVigente());
        }

        @Test
        void unaConfirmadaPuedeAceptarseHastaElUltimoInstanteDeSuVigencia() {
            var oferta = en("CONFIRMADA");

            assertThat(oferta.verificarAceptable(FIN_VIGENCIA.minusNanos(1), LIMA)).isInstanceOf(Result.Ok.class);
            assertThat(err(oferta.verificarAceptable(FIN_VIGENCIA, LIMA)))
                    .isEqualTo(new ErrorCredito.OfertaNoVigente());
        }
    }

    @Nested
    class Vencer {
        @ParameterizedTest(name = "una oferta {0} vence al terminar su vigencia")
        @ValueSource(strings = {"PENDIENTE_EFA", "CONFIRMADA"})
        void lasOfertasEnCursoVencenAlFinDeSuVigencia(String estado) {
            var oferta = en(estado);

            assertThat(err(oferta.vencer(FIN_VIGENCIA.minusNanos(1), LIMA)))
                    .isEqualTo(new ErrorCredito.OfertaAunVigente());

            var r = oferta.vencer(FIN_VIGENCIA.plusDays(3), LIMA);

            assertThat(r).isInstanceOf(Result.Ok.class);
            assertThat(oferta.getEstado()).isEqualTo("VENCIDA");
            // el cambio queda fechado en el fin de la vigencia, no en el momento en que se detectó
            assertThat(((Result.Ok<CambioEstado, ErrorCredito>) r).valor().fecha()).isEqualTo(FIN_VIGENCIA);
        }

        @ParameterizedTest(name = "una oferta {0} no vence")
        @ValueSource(strings = {"DENEGADA", "ACEPTADA", "VENCIDA"})
        void lasOfertasTerminadasNoVencen(String estado) {
            var oferta = en(estado);

            assertThat(err(oferta.vencer(FIN_VIGENCIA.plusDays(3), LIMA))).isEqualTo(estadoInvalido(estado));
            assertThat(oferta.actualizarVencimientos(FIN_VIGENCIA.plusDays(3), LIMA, Duration.ofHours(48))).isFalse();
            assertThat(oferta.getEstado()).isEqualTo(estado);
        }
    }

    @Nested
    class DesignarAval {
        @ParameterizedTest(name = "en una oferta {0} no se gestionan avales")
        @ValueSource(strings = {"CONFIRMADA", "DENEGADA", "ACEPTADA", "VENCIDA"})
        void soloMientrasEsperaALaEfaSePuedeDesignarAval(String estado) {
            var oferta = en(estado);

            var r = oferta.designarAval(AVAL, 3, AHORA);

            assertThat(err(r)).isEqualTo(estadoInvalido(estado));
            assertThat(oferta.getAvales()).isEmpty();
        }
    }

    @Nested
    class ConsultasDeEstado {
        @ParameterizedTest(name = "{0}: enCurso={1}, esperaEfa={2}, confirmada={3}, aceptada={4}")
        @CsvSource({
                "PENDIENTE_EFA, true,  true,  false, false",
                "CONFIRMADA,    true,  false, true,  false",
                "ACEPTADA,      false, false, false, true",
                "DENEGADA,      false, false, false, false",
                "VENCIDA,       false, false, false, false"
        })
        void cadaEstadoRespondeSusConsultas(String estado, boolean enCurso, boolean esperaEfa,
                                            boolean confirmada, boolean aceptada) {
            var oferta = en(estado);

            assertThat(oferta.enCurso()).isEqualTo(enCurso);
            assertThat(oferta.esperaDecisionEfa()).isEqualTo(esperaEfa);
            assertThat(oferta.estaConfirmada()).isEqualTo(confirmada);
            assertThat(oferta.estaAceptada()).isEqualTo(aceptada);
        }

        @Test
        void unaPendienteQueYaTieneCodigoNoSeVuelveAEnviarALaEfa() {
            var oferta = reconstituir("PENDIENTE_EFA", "EFA-S-9", null, null);

            assertThat(oferta.listaParaEfa()).isFalse();
        }
    }

    @Nested
    class Reconstitucion {
        @ParameterizedTest(name = "una oferta {0} sin condiciones de la EFA es inválida")
        @ValueSource(strings = {"CONFIRMADA", "ACEPTADA"})
        void confirmadaOAceptadaRequierenCodigoYCondiciones(String estado) {
            assertThatThrownBy(() -> reconstituir(estado, "EFA-S-1", null, null))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> reconstituir(estado, null, CONDICIONES, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void unaDenegadaRequiereMotivo() {
            assertThatThrownBy(() -> reconstituir("DENEGADA", "EFA-S-1", null, null))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("motivo");
        }

        @Test
        void unaDenegadaConMotivoSeRecupera() {
            var oferta = reconstituir("DENEGADA", "EFA-S-1", null, "Sobreendeudamiento");

            assertThat(oferta.getEstado()).isEqualTo("DENEGADA");
            assertThat(oferta.getMotivoDenegacion()).isEqualTo("Sobreendeudamiento");
            assertThat(oferta.enCurso()).isFalse();
        }

        @Test
        void unEstadoDesconocidoSeRechaza() {
            assertThatThrownBy(() -> reconstituir("ANULADA", null, null, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("ANULADA");
        }

        @Test
        void conDatosCompletosRecuperaLaOfertaTalComoSeGuardo() {
            var oferta = reconstituir("CONFIRMADA", "EFA-S-1", CONDICIONES, null);

            assertThat(oferta.getId()).isEqualTo(5L);
            assertThat(oferta.getVersion()).isEqualTo(3L);
            assertThat(oferta.getFecha()).isEqualTo(AHORA);
            assertThat(oferta.getVigenteHasta()).isEqualTo(LocalDate.of(2026, 11, 16));
            assertThat(oferta.estaConfirmada()).isTrue();
        }
    }

    private static Oferta reconstituir(String estado, String codigo, CondicionesCredito condiciones, String motivo) {
        return Oferta.reconstituir(5L, 10L, DEUDOR, codigo, estado, condiciones, motivo, null,
                new Vigencia(AHORA, LocalDate.of(2026, 11, 16)), 3L, List.of());
    }
}
