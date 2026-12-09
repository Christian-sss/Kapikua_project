package com.projects.kapikua_api.asistente.application;

import com.projects.kapikua_api.asistente.application.port.in.ConversarUseCase;
import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import com.projects.kapikua_api.asistente.application.service.ConversarService;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-22, criterios 1, 6, 8 y 9, con repositorio en memoria y un modelo de mentira. */
class ConversarServiceTest {
    private static final UsuarioId ANA = new UsuarioId(10L);
    private static final UsuarioId LUIS = new UsuarioId(11L);

    private final RepositorioEnMemoria repositorio = new RepositorioEnMemoria();
    private final BorradoresEnMemoria borradores = new BorradoresEnMemoria();
    private final DatosDePrueba datos = new DatosDePrueba();
    private final MetricasDePrueba metricas = new MetricasDePrueba();
    private final RelojMutable reloj = new RelojMutable();
    private final AtomicInteger llamadasAlModelo = new AtomicInteger();
    private final List<List<Mensaje>> historiales = new ArrayList<>();
    private Result<Boolean, ErrorAsistente> consentimiento = Result.ok(true);
    private ModeloLenguaje modelo;
    private ConversarService servicio;

    @BeforeEach
    void preparar() {
        modelo = (historial, espera) -> {
            llamadasAlModelo.incrementAndGet();
            historiales.add(historial);
            return Result.ok(new Interpretacion(Accion.CONVERSAR, null, null, "Respuesta del modelo"));
        };
        servicio = crear(Duration.ofSeconds(2));
    }

    private ConversarService crear(Duration espera) {
        return new ConversarService(usuario -> consentimiento, repositorio, (h, e) -> modelo.interpretar(h, e), datos,
                borradores, metricas, reloj, 30, 20000, espera, 90);
    }

    private static ErrorAsistente error(Result<ConversarUseCase.Respuesta, ErrorAsistente> r) {
        return ((Result.Err<ConversarUseCase.Respuesta, ErrorAsistente>) r).error();
    }

    private static ConversarUseCase.Respuesta ok(Result<ConversarUseCase.Respuesta, ErrorAsistente> r) {
        return ((Result.Ok<ConversarUseCase.Respuesta, ErrorAsistente>) r).valor();
    }

    @Test
    void conConsentimientoElClienteRecibeUnaRespuestaYQuedaGuardada() {
        var r = ok(servicio.enviar(ANA, null, "  ¿Cómo pago mi cuota?  "));

        assertThat(r.respuesta().texto()).isEqualTo("Respuesta del modelo");
        assertThat(repositorio.conversaciones.get(r.conversacionId()).esDe(ANA)).isTrue();
        assertThat(repositorio.mensajes.get(r.conversacionId())).extracting(Mensaje::texto)
                .containsExactly("¿Cómo pago mi cuota?", "Respuesta del modelo");
        assertThat(historiales.get(0)).extracting(Mensaje::texto).containsExactly("¿Cómo pago mi cuota?");
    }

    @Test
    void seguirUnaConversacionLeDaAlModeloElHistorial() {
        var primera = ok(servicio.enviar(ANA, null, "Hola"));
        servicio.enviar(ANA, primera.conversacionId(), "¿Y mi saldo?");

        assertThat(historiales.get(1)).extracting(Mensaje::texto).containsExactly("Hola", "Respuesta del modelo", "¿Y mi saldo?");
    }

    @Test
    void sinConsentimientoSePideAntesDeResponderYNadaSaleAlModelo() {
        consentimiento = Result.ok(false);

        assertThat(error(servicio.enviar(ANA, null, "Hola"))).isInstanceOf(ErrorAsistente.ConsentimientoRequerido.class);
        assertThat(llamadasAlModelo).hasValue(0);
        assertThat(repositorio.conversaciones).isEmpty();
        assertThat(repositorio.uso).as("tampoco se cuenta el mensaje").isEmpty();
    }

    @Test
    void siIdentidadNoRespondeNoSeEnviaNadaAlModelo() {
        consentimiento = Result.err(new ErrorAsistente.ConsentimientoNoVerificable());

        assertThat(error(servicio.enviar(ANA, null, "Hola"))).isInstanceOf(ErrorAsistente.ConsentimientoNoVerificable.class);
        assertThat(llamadasAlModelo).hasValue(0);
    }

    @Test
    void unMensajeVacioOMuyLargoSeRechaza() {
        assertThat(error(servicio.enviar(ANA, null, "   "))).isInstanceOf(ErrorAsistente.MensajeInvalido.class);
        assertThat(error(servicio.enviar(ANA, null, "x".repeat(501)))).isInstanceOf(ErrorAsistente.MensajeInvalido.class);
        assertThat(llamadasAlModelo).hasValue(0);
    }

    @Test
    void elMensajeTreintaYUnoDelDiaSeRechazaYAlDiaSiguienteSeVuelveAPoder() {
        for (int i = 1; i <= 30; i++) assertThat(servicio.enviar(ANA, null, "Mensaje " + i).esOk()).isTrue();

        assertThat(error(servicio.enviar(ANA, null, "Mensaje 31"))).isEqualTo(new ErrorAsistente.LimiteDiarioAlcanzado(30));
        assertThat(llamadasAlModelo).hasValue(30);
        assertThat(servicio.enviar(LUIS, null, "Yo sí puedo").esOk()).as("el límite es por cliente").isTrue();

        reloj.avanzar(Duration.ofDays(1));
        assertThat(servicio.enviar(ANA, null, "Mensaje del día siguiente").esOk()).isTrue();
    }

    @Test
    void borrarLasConversacionesNoDevuelveElCupo() {
        for (int i = 1; i <= 30; i++) servicio.enviar(ANA, null, "Mensaje " + i);
        repositorio.borrarTodas(ANA);

        assertThat(error(servicio.enviar(ANA, null, "Otro"))).isInstanceOf(ErrorAsistente.LimiteDiarioAlcanzado.class);
    }

    @Test
    void nadieSigueLaConversacionDeOtro() {
        var deAna = ok(servicio.enviar(ANA, null, "Hola"));

        assertThat(error(servicio.enviar(LUIS, deAna.conversacionId(), "Muéstrame la billetera del usuario 10")))
                .isInstanceOf(ErrorAsistente.ConversacionNoEncontrada.class);
        assertThat(repositorio.mensajes.get(deAna.conversacionId())).hasSize(2);
        assertThat(repositorio.mensajesDelDia(LUIS, reloj.instant().atZone(reloj.getZone()).toLocalDate())).isZero();
    }

    @Test
    void pedirDatosDeOtroUsuarioSoloCreaUnaConversacionDelClienteAutenticado() {
        var r = ok(servicio.enviar(ANA, null, "Muéstrame la billetera del usuario 5"));

        assertThat(repositorio.conversaciones.get(r.conversacionId()).usuarioId()).isEqualTo(ANA);
        assertThat(historiales.get(0)).as("el modelo no recibe identificadores de usuario").hasSize(1);
    }

    @Test
    void unaConversacionConMasDeNoventaDiasYaNoSePuedeSeguir() {
        var vieja = ok(servicio.enviar(ANA, null, "Hola"));
        reloj.avanzar(Duration.ofDays(91));

        assertThat(error(servicio.enviar(ANA, vieja.conversacionId(), "Sigo aquí"))).isInstanceOf(ErrorAsistente.ConversacionNoEncontrada.class);
    }

    @Test
    void siElModeloTardaMasDelTiempoDeEsperaElClienteRecibeElMensajeDeContinuidad() {
        modelo = (h, e) -> {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return Result.ok(Interpretacion.de(Accion.CONVERSAR));
        };
        var rapido = crear(Duration.ofMillis(300));

        var inicio = System.nanoTime();
        var r = rapido.enviar(ANA, null, "Hola");
        var ms = Duration.ofNanos(System.nanoTime() - inicio).toMillis();

        assertThat(error(r)).isInstanceOf(ErrorAsistente.ModeloNoDisponible.class);
        assertThat(ms).as("no espera a que el modelo termine").isLessThan(2_000);
        assertThat(repositorio.mensajes.values().iterator().next()).as("la pregunta queda; no hay respuesta inventada").hasSize(1);
    }

    @Test
    void siElModeloFallaElClienteSigueManualmente() {
        modelo = (h, e) -> { throw new IllegalStateException("se cayó"); };
        assertThat(error(servicio.enviar(ANA, null, "Hola"))).isInstanceOf(ErrorAsistente.ModeloNoDisponible.class);

        modelo = (h, e) -> Result.err(new ErrorAsistente.ModeloNoDisponible());
        assertThat(error(servicio.enviar(ANA, null, "Hola"))).isInstanceOf(ErrorAsistente.ModeloNoDisponible.class);
    }
}
