package com.projects.kapikua_api.asistente.application;

import com.projects.kapikua_api.asistente.application.port.in.ConsultarConversacionesUseCase.Estado;
import com.projects.kapikua_api.asistente.application.service.ConversacionesService;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-22, criterio 10: lo borrado, lo ajeno y lo que pasó el plazo de conservación no se puede consultar. */
class ConversacionesServiceTest {
    private static final UsuarioId ANA = new UsuarioId(10L);
    private static final UsuarioId LUIS = new UsuarioId(11L);

    private final RepositorioEnMemoria repositorio = new RepositorioEnMemoria();
    private final RelojMutable reloj = new RelojMutable();
    private Result<Boolean, ErrorAsistente> consentimiento = Result.ok(true);
    private ConversacionesService servicio;

    @BeforeEach
    void preparar() {
        servicio = new ConversacionesService(repositorio, usuario -> consentimiento, new BorradoresEnMemoria(), reloj, 30, 90);
    }

    private long conversacion(UsuarioId usuario, String primerMensaje) {
        var ahora = OffsetDateTime.now(reloj);
        var c = repositorio.crear(usuario, ahora);
        repositorio.agregar(c.id(), Mensaje.delCliente(primerMensaje, ahora));
        repositorio.agregar(c.id(), Mensaje.delAsistente("Respuesta", ahora));
        return c.id();
    }

    @Test
    void elEstadoDiceSiHayConsentimientoYCuantosMensajesQuedan() {
        repositorio.reservarMensaje(ANA, OffsetDateTime.now(reloj).toLocalDate(), 30);
        repositorio.reservarMensaje(ANA, OffsetDateTime.now(reloj).toLocalDate(), 30);

        assertThat(servicio.estado(ANA)).isEqualTo(Result.ok(new Estado(true, 30, 28)));

        consentimiento = Result.ok(false);
        assertThat(servicio.estado(ANA)).isEqualTo(Result.ok(new Estado(false, 30, 28)));

        consentimiento = Result.err(new ErrorAsistente.ConsentimientoNoVerificable());
        assertThat(servicio.estado(ANA).esOk()).isFalse();
    }

    @Test
    void listaSoloLasConversacionesDelClienteConUnTituloCorto() {
        conversacion(ANA, "x".repeat(100));
        conversacion(ANA, "Hola");
        conversacion(LUIS, "De otro cliente");

        var lista = servicio.listar(ANA);

        assertThat(lista).hasSize(2);
        assertThat(lista).extracting(r -> r.titulo().length()).containsExactlyInAnyOrder(60, 4);
        assertThat(lista.stream().map(r -> r.titulo())).noneMatch(t -> t.contains("otro cliente"));
        assertThat(servicio.listar(new UsuarioId(99L))).isEmpty();
    }

    @Test
    void unaConversacionSinMensajesDelClienteSeTitulaConversacion() {
        repositorio.crear(ANA, OffsetDateTime.now(reloj));
        assertThat(servicio.listar(ANA)).extracting(r -> r.titulo()).containsExactly("Conversación");
    }

    @Test
    void elClienteSoloVeSusConversaciones() {
        var id = conversacion(ANA, "Hola");

        assertThat(servicio.ver(ANA, id)).isInstanceOfSatisfying(Result.Ok.class, ok -> assertThat(ok.valor()).isNotNull());
        assertThat(servicio.ver(LUIS, id)).isInstanceOfSatisfying(Result.Err.class,
                e -> assertThat(e.error()).isInstanceOf(ErrorAsistente.ConversacionNoEncontrada.class));
        assertThat(servicio.ver(ANA, 999L).esOk()).isFalse();
    }

    @Test
    void unaConversacionBorradaYaNoSePuedeConsultar() {
        var id = conversacion(ANA, "Hola");
        var otra = conversacion(LUIS, "Otra");

        assertThat(servicio.borrar(LUIS, id).esOk()).as("no se borra la de otro").isFalse();
        assertThat(servicio.borrar(ANA, id).esOk()).isTrue();

        assertThat(servicio.ver(ANA, id).esOk()).isFalse();
        assertThat(servicio.borrar(ANA, id).esOk()).as("ya no existe").isFalse();
        assertThat(servicio.ver(LUIS, otra).esOk()).isTrue();
    }

    @Test
    void borrarTodasBorraSoloLasDelCliente() {
        conversacion(ANA, "Una");
        conversacion(ANA, "Dos");
        var deLuis = conversacion(LUIS, "Tres");

        assertThat(servicio.borrarTodas(ANA)).isEqualTo(2);
        assertThat(servicio.listar(ANA)).isEmpty();
        assertThat(servicio.ver(LUIS, deLuis).esOk()).isTrue();
    }

    @Test
    void conMasDeNoventaDiasYaNoSeConsultaYLaPurgaLaBorra() {
        var vieja = conversacion(ANA, "Antigua");
        reloj.avanzar(Duration.ofDays(60));
        var reciente = conversacion(ANA, "Reciente");
        reloj.avanzar(Duration.ofDays(31));

        assertThat(servicio.ver(ANA, vieja).esOk()).as("pasó el plazo").isFalse();
        assertThat(servicio.listar(ANA)).hasSize(1);
        assertThat(repositorio.conversaciones).as("todavía no se purga").hasSize(2);

        assertThat(servicio.purgarVencidas()).isEqualTo(1);
        assertThat(repositorio.conversaciones).containsOnlyKeys(reciente);
        assertThat(servicio.purgarVencidas()).isZero();
    }
}
