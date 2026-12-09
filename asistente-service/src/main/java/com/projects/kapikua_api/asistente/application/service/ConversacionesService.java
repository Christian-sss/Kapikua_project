package com.projects.kapikua_api.asistente.application.service;

import com.projects.kapikua_api.asistente.application.port.in.BorrarConversacionesUseCase;
import com.projects.kapikua_api.asistente.application.port.in.ConsultarConversacionesUseCase;
import com.projects.kapikua_api.asistente.application.port.out.BorradorRepositoryPort;
import com.projects.kapikua_api.asistente.application.port.out.ConsentimientoAsistente;
import com.projects.kapikua_api.asistente.application.port.out.ConversacionRepositoryPort;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Conservacion;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

/** Consultar y borrar conversaciones: el cliente solo ve y borra las suyas, dentro del plazo de conservación. */
@Service
public class ConversacionesService implements ConsultarConversacionesUseCase, BorrarConversacionesUseCase {
    private static final Logger log = LoggerFactory.getLogger(ConversacionesService.class);
    static final int LARGO_TITULO = 60;

    private final ConversacionRepositoryPort conversaciones;
    private final ConsentimientoAsistente consentimiento;
    private final BorradorRepositoryPort borradores;
    private final Clock clock;
    private final int mensajesDiarios;
    private final Conservacion conservacion;

    public ConversacionesService(ConversacionRepositoryPort conversaciones, ConsentimientoAsistente consentimiento,
                                 BorradorRepositoryPort borradores, Clock clock,
                                 @Value("${kapikua.asistente.mensajes-diarios:30}") int mensajesDiarios,
                                 @Value("${kapikua.asistente.conservacion-dias:90}") int conservacionDias) {
        this.conversaciones = conversaciones;
        this.consentimiento = consentimiento;
        this.borradores = borradores;
        this.clock = clock;
        this.mensajesDiarios = mensajesDiarios;
        this.conservacion = new Conservacion(conservacionDias);
    }

    @Override
    public Result<Estado, ErrorAsistente> estado(UsuarioId usuarioId) {
        return consentimiento.vigente(usuarioId).map(otorgado -> {
            var usados = conversaciones.mensajesDelDia(usuarioId, OffsetDateTime.now(clock).toLocalDate());
            return new Estado(otorgado, mensajesDiarios, Math.max(0, mensajesDiarios - usados));
        });
    }

    @Override
    public List<Resumen> listar(UsuarioId usuarioId) {
        return conversaciones.listar(usuarioId, desde()).stream()
                .map(r -> new Resumen(r.id(), titulo(r.primerMensaje()), r.actualizada()))
                .toList();
    }

    @Override
    public Result<Detalle, ErrorAsistente> ver(UsuarioId usuarioId, long conversacionId) {
        return conversaciones.porId(usuarioId, conversacionId, desde())
                .<Result<Detalle, ErrorAsistente>>map(c -> Result.ok(new Detalle(c.id(),
                        conversaciones.ultimos(c.id(), Integer.MAX_VALUE))))
                .orElseGet(() -> Result.err(new ErrorAsistente.ConversacionNoEncontrada()));
    }

    @Override
    public Result<Void, ErrorAsistente> borrar(UsuarioId usuarioId, long conversacionId) {
        return conversaciones.borrar(usuarioId, conversacionId)
                ? Result.ok() : Result.err(new ErrorAsistente.ConversacionNoEncontrada());
    }

    @Override
    public int borrarTodas(UsuarioId usuarioId) {
        return conversaciones.borrarTodas(usuarioId);
    }

    @Override
    public int purgarVencidas() {
        var ahora = OffsetDateTime.now(clock);
        var borradas = conversaciones.purgar(conservacion.vigenteDesde(ahora), ahora.toLocalDate().minusDays(1));
        var vencidos = borradores.purgarVencidosAntesDe(ahora.minusDays(1));
        log.info("asistente.purga conversaciones_borradas={} borradores_borrados={}", borradas, vencidos);
        return borradas;
    }

    private OffsetDateTime desde() {
        return conservacion.vigenteDesde(OffsetDateTime.now(clock));
    }

    private static String titulo(String primerMensaje) {
        if (primerMensaje == null || primerMensaje.isBlank()) return "Conversación";
        return primerMensaje.length() <= LARGO_TITULO ? primerMensaje : primerMensaje.substring(0, LARGO_TITULO - 1) + "…";
    }
}
