package com.projects.kapikua_api.asistente.application.port.out;

import com.projects.kapikua_api.asistente.domain.model.Conversacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface ConversacionRepositoryPort {
    Conversacion crear(UsuarioId usuarioId, OffsetDateTime ahora);

    /** Solo si es del usuario y se actualizó desde {@code vigenteDesde} (plazo de conservación). */
    Optional<Conversacion> porId(UsuarioId usuarioId, long id, OffsetDateTime vigenteDesde);

    List<ResumenGuardado> listar(UsuarioId usuarioId, OffsetDateTime vigenteDesde);

    void agregar(long conversacionId, Mensaje mensaje);

    /** Los últimos {@code limite} mensajes, del más antiguo al más reciente. */
    List<Mensaje> ultimos(long conversacionId, int limite);

    /**
     * Cuenta un mensaje del día si todavía no se llegó al máximo; es atómico, así dos mensajes a la vez no se pasan
     * del límite. El contador es aparte de las conversaciones: borrar una conversación no devuelve mensajes.
     */
    boolean reservarMensaje(UsuarioId usuarioId, LocalDate dia, int maximo);

    /**
     * Cuenta una llamada al proveedor del modelo en el mes de {@code mes} (su primer día) si todavía no se llegó al tope;
     * es atómico. Es el control de costos: el proveedor cobra por uso.
     */
    boolean reservarLlamadaAlModelo(LocalDate mes, int maximo);

    int mensajesDelDia(UsuarioId usuarioId, LocalDate dia);

    boolean borrar(UsuarioId usuarioId, long id);

    int borrarTodas(UsuarioId usuarioId);

    /** Borra lo actualizado antes de {@code limite} y los contadores anteriores a {@code diaLimite}. */
    int purgar(OffsetDateTime limite, LocalDate diaLimite);

    record ResumenGuardado(long id, String primerMensaje, OffsetDateTime actualizada) {}
}
