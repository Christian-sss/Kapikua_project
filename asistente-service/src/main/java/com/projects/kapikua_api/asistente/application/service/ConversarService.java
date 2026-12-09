package com.projects.kapikua_api.asistente.application.service;

import com.projects.kapikua_api.asistente.application.port.in.ConversarUseCase;
import com.projects.kapikua_api.asistente.application.port.out.BorradorRepositoryPort;
import com.projects.kapikua_api.asistente.application.port.out.ConsentimientoAsistente;
import com.projects.kapikua_api.asistente.application.port.out.ConversacionRepositoryPort;
import com.projects.kapikua_api.asistente.application.port.out.DatosClienteConsulta;
import com.projects.kapikua_api.asistente.application.port.out.MetricasAsistente;
import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Conservacion;
import com.projects.kapikua_api.asistente.domain.model.Conversacion;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.asistente.domain.model.TextoDelCliente;
import com.projects.kapikua_api.asistente.domain.service.Minimizador;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Caso de uso del chat. El orden importa: primero se valida el texto y el consentimiento, y solo entonces se cuenta el
 * mensaje y se llama al modelo. No hay transacción abierta mientras el modelo responde, y los registros solo dicen
 * cuánto tardó y cómo terminó, nunca el contenido.
 */
@Service
public class ConversarService implements ConversarUseCase {
    private static final Logger log = LoggerFactory.getLogger(ConversarService.class);
    static final int MENSAJES_DE_CONTEXTO = 20;

    private final ConsentimientoAsistente consentimiento;
    private final ConversacionRepositoryPort conversaciones;
    private final ModeloLenguaje modelo;
    private final PreparadorDeRespuestas preparador;
    private final MetricasAsistente metricas;
    private final Clock clock;
    private final int mensajesDiarios;
    private final int llamadasMensuales;
    private final Duration espera;
    private final Conservacion conservacion;

    public ConversarService(ConsentimientoAsistente consentimiento, ConversacionRepositoryPort conversaciones,
                            ModeloLenguaje modelo, DatosClienteConsulta datos, BorradorRepositoryPort borradores,
                            MetricasAsistente metricas, Clock clock,
                            @Value("${kapikua.asistente.mensajes-diarios:30}") int mensajesDiarios,
                            @Value("${kapikua.asistente.llamadas-mensuales:20000}") int llamadasMensuales,
                            @Value("${kapikua.asistente.espera-modelo:20s}") Duration espera,
                            @Value("${kapikua.asistente.conservacion-dias:90}") int conservacionDias) {
        this.consentimiento = consentimiento;
        this.conversaciones = conversaciones;
        this.modelo = modelo;
        this.preparador = new PreparadorDeRespuestas(datos, borradores);
        this.clock = clock;
        this.metricas = metricas;
        this.llamadasMensuales = llamadasMensuales;
        this.mensajesDiarios = mensajesDiarios;
        this.espera = espera;
        this.conservacion = new Conservacion(conservacionDias);
    }

    @Override
    public Result<Respuesta, ErrorAsistente> enviar(UsuarioId usuarioId, Long conversacionId, String textoCrudo) {
        return TextoDelCliente.validar(textoCrudo)
                .flatMap(texto -> consentimiento.vigente(usuarioId).flatMap(otorgado -> otorgado
                        ? Result.<String, ErrorAsistente>ok(texto)
                        : Result.<String, ErrorAsistente>err(new ErrorAsistente.ConsentimientoRequerido())))
                .flatMap(texto -> conversar(usuarioId, conversacionId, texto));
    }

    private Result<Respuesta, ErrorAsistente> conversar(UsuarioId usuarioId, Long conversacionId, String texto) {
        var ahora = OffsetDateTime.now(clock);
        Conversacion conversacion = null;
        if (conversacionId != null) {
            conversacion = conversaciones.porId(usuarioId, conversacionId, conservacion.vigenteDesde(ahora)).orElse(null);
            if (conversacion == null) return Result.err(new ErrorAsistente.ConversacionNoEncontrada());
        }

        if (!conversaciones.reservarMensaje(usuarioId, ahora.toLocalDate(), mensajesDiarios)) {
            metricas.rechazo("limite_diario");
            return Result.err(new ErrorAsistente.LimiteDiarioAlcanzado(mensajesDiarios));
        }
        metricas.mensajeRecibido();
        if (conversacion == null) conversacion = conversaciones.crear(usuarioId, ahora);

        conversaciones.agregar(conversacion.id(), Mensaje.delCliente(texto, ahora));
        var historial = conversaciones.ultimos(conversacion.id(), MENSAJES_DE_CONTEXTO);

        var id = conversacion.id();
        if (!conversaciones.reservarLlamadaAlModelo(ahora.toLocalDate().withDayOfMonth(1), llamadasMensuales)) {
            metricas.rechazo("presupuesto_mensual");
            return Result.err(new ErrorAsistente.PresupuestoMensualAgotado());
        }
        return preguntarAlModelo(minimizado(historial)).map(interpretacion -> {
            var momento = OffsetDateTime.now(clock);
            var tarjeta = preparador.tarjeta(usuarioId, interpretacion, momento);
            var mensaje = Mensaje.delAsistente(interpretacion.respuesta(), momento, tarjeta);
            conversaciones.agregar(id, mensaje);
            return new Respuesta(id, mensaje);
        });
    }

    /** El modelo corre aparte y nunca se espera más del tiempo fijado, aunque su adaptador no respete el plazo. */
    private Result<Interpretacion, ErrorAsistente> preguntarAlModelo(List<Mensaje> historial) {
        var inicio = System.nanoTime();
        var llamada = CompletableFuture.supplyAsync(() -> modelo.interpretar(historial, espera),
                tarea -> Thread.ofVirtual().name("asistente-modelo").start(tarea));
        try {
            var resultado = llamada.get(espera.toMillis(), TimeUnit.MILLISECONDS);
            registrar(inicio, resultado.esOk() ? "ok" : "error");
            return resultado;
        } catch (TimeoutException e) {
            llamada.cancel(true);
            registrar(inicio, "tiempo_agotado");
        } catch (InterruptedException e) {
            llamada.cancel(true);
            Thread.currentThread().interrupt();
            registrar(inicio, "interrumpido");
        } catch (ExecutionException e) {
            registrar(inicio, "falla");
        }
        return Result.err(new ErrorAsistente.ModeloNoDisponible());
    }

    /** Al proveedor solo va el texto, sin tarjetas con cifras y con DNI, celulares y correos enmascarados. */
    private static List<Mensaje> minimizado(List<Mensaje> historial) {
        return historial.stream().map(m -> new Mensaje(m.rol(), Minimizador.enmascarar(m.texto()), m.fecha())).toList();
    }

    private void registrar(long inicio, String resultado) {
        var ms = Duration.ofNanos(System.nanoTime() - inicio).toMillis();
        metricas.llamadaAlModelo(resultado, ms);
        log.info("asistente.modelo resultado={} ms={}", resultado, ms);
    }
}
