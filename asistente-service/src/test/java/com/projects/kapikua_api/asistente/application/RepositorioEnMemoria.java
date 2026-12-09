package com.projects.kapikua_api.asistente.application;

import com.projects.kapikua_api.asistente.application.port.out.ConversacionRepositoryPort;
import com.projects.kapikua_api.asistente.domain.model.Conversacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Doble de prueba del repositorio: mismas reglas que el SQL (dueño, plazo, cupo diario) sin base de datos. */
class RepositorioEnMemoria implements ConversacionRepositoryPort {
    private long siguiente = 1;
    final Map<Long, Conversacion> conversaciones = new HashMap<>();
    final Map<Long, List<Mensaje>> mensajes = new HashMap<>();
    final Map<String, Integer> uso = new HashMap<>();

    @Override
    public synchronized Conversacion crear(UsuarioId usuarioId, OffsetDateTime ahora) {
        var c = new Conversacion(siguiente++, usuarioId, ahora, ahora);
        conversaciones.put(c.id(), c);
        mensajes.put(c.id(), new ArrayList<>());
        return c;
    }

    @Override
    public Optional<Conversacion> porId(UsuarioId usuarioId, long id, OffsetDateTime vigenteDesde) {
        return Optional.ofNullable(conversaciones.get(id))
                .filter(c -> c.esDe(usuarioId) && !c.actualizada().isBefore(vigenteDesde));
    }

    @Override
    public List<ResumenGuardado> listar(UsuarioId usuarioId, OffsetDateTime vigenteDesde) {
        return conversaciones.values().stream()
                .filter(c -> c.esDe(usuarioId) && !c.actualizada().isBefore(vigenteDesde))
                .sorted((a, b) -> b.actualizada().compareTo(a.actualizada()))
                .map(c -> new ResumenGuardado(c.id(), mensajes.get(c.id()).stream().filter(Mensaje::esDelCliente)
                        .map(Mensaje::texto).findFirst().orElse(null), c.actualizada()))
                .toList();
    }

    @Override
    public synchronized void agregar(long conversacionId, Mensaje mensaje) {
        mensajes.get(conversacionId).add(mensaje);
        var c = conversaciones.get(conversacionId);
        conversaciones.put(c.id(), new Conversacion(c.id(), c.usuarioId(), c.creada(), mensaje.fecha()));
    }

    @Override
    public List<Mensaje> ultimos(long conversacionId, int limite) {
        var todos = mensajes.get(conversacionId);
        return List.copyOf(todos.subList(Math.max(0, todos.size() - limite), todos.size()));
    }

    @Override
    public synchronized boolean reservarMensaje(UsuarioId usuarioId, LocalDate dia, int maximo) {
        var clave = usuarioId.valor() + "|" + dia;
        var usados = uso.getOrDefault(clave, 0);
        if (usados >= maximo) return false;
        uso.put(clave, usados + 1);
        return true;
    }

    final Map<LocalDate, Integer> llamadasPorMes = new HashMap<>();

    @Override
    public synchronized boolean reservarLlamadaAlModelo(LocalDate mes, int maximo) {
        var usadas = llamadasPorMes.getOrDefault(mes, 0);
        if (usadas >= maximo) return false;
        llamadasPorMes.put(mes, usadas + 1);
        return true;
    }

    @Override
    public int mensajesDelDia(UsuarioId usuarioId, LocalDate dia) {
        return uso.getOrDefault(usuarioId.valor() + "|" + dia, 0);
    }

    @Override
    public boolean borrar(UsuarioId usuarioId, long id) {
        if (!Optional.ofNullable(conversaciones.get(id)).map(c -> c.esDe(usuarioId)).orElse(false)) return false;
        conversaciones.remove(id);
        mensajes.remove(id);
        return true;
    }

    @Override
    public int borrarTodas(UsuarioId usuarioId) {
        var propias = conversaciones.values().stream().filter(c -> c.esDe(usuarioId)).map(Conversacion::id).toList();
        propias.forEach(id -> { conversaciones.remove(id); mensajes.remove(id); });
        return propias.size();
    }

    @Override
    public int purgar(OffsetDateTime limite, LocalDate diaLimite) {
        var vencidas = conversaciones.values().stream().filter(c -> c.actualizada().isBefore(limite)).map(Conversacion::id).toList();
        vencidas.forEach(id -> { conversaciones.remove(id); mensajes.remove(id); });
        uso.keySet().removeIf(k -> LocalDate.parse(k.substring(k.indexOf('|') + 1)).isBefore(diaLimite));
        return vencidas.size();
    }
}
