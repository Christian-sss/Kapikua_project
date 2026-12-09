package com.projects.kapikua_api.asistente.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.asistente.application.port.out.ConversacionRepositoryPort;
import com.projects.kapikua_api.asistente.domain.model.Conversacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.asistente.domain.model.RolMensaje;
import com.projects.kapikua_api.asistente.domain.model.Tarjeta;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.infrastructure.HoraLocal;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Persistencia con SQL propio (JdbcClient). Todo lo que se lee lleva el usuario en el WHERE: nunca se confía en el id solo. */
@Component
class ConversacionJdbcAdapter implements ConversacionRepositoryPort {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    ConversacionJdbcAdapter(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Conversacion crear(UsuarioId usuarioId, OffsetDateTime ahora) {
        var id = jdbc.sql("""
                        insert into asistente.conversacion (usuario_id, creada, actualizada)
                        values (:usuario, :ahora, :ahora) returning id""")
                .param("usuario", usuarioId.valor()).param("ahora", ahora)
                .query(Long.class).single();
        return new Conversacion(id, usuarioId, ahora, ahora);
    }

    @Override
    public Optional<Conversacion> porId(UsuarioId usuarioId, long id, OffsetDateTime vigenteDesde) {
        return jdbc.sql("""
                        select id, usuario_id, creada, actualizada from asistente.conversacion
                        where id = :id and usuario_id = :usuario and actualizada >= :desde""")
                .param("id", id).param("usuario", usuarioId.valor()).param("desde", vigenteDesde)
                .query((rs, n) -> new Conversacion(rs.getLong("id"), new UsuarioId(rs.getLong("usuario_id")),
                        HoraLocal.leer(rs, "creada"), HoraLocal.leer(rs, "actualizada")))
                .optional();
    }

    @Override
    public List<ResumenGuardado> listar(UsuarioId usuarioId, OffsetDateTime vigenteDesde) {
        return jdbc.sql("""
                        select c.id, c.actualizada,
                               (select m.texto from asistente.mensaje m
                                 where m.conversacion_id = c.id and m.rol = 'CLIENTE' order by m.id limit 1) as primero
                          from asistente.conversacion c
                         where c.usuario_id = :usuario and c.actualizada >= :desde
                         order by c.actualizada desc, c.id desc""")
                .param("usuario", usuarioId.valor()).param("desde", vigenteDesde)
                .query((rs, n) -> new ResumenGuardado(rs.getLong("id"), rs.getString("primero"),
                        HoraLocal.leer(rs, "actualizada")))
                .list();
    }

    @Override
    @Transactional
    public void agregar(long conversacionId, Mensaje mensaje) {
        jdbc.sql("""
                        insert into asistente.mensaje (conversacion_id, rol, texto, creado, tarjeta)
                        values (:conversacion, :rol, :texto, :fecha, cast(:tarjeta as jsonb))""")
                .param("conversacion", conversacionId).param("rol", mensaje.rol().name())
                .param("tarjeta", mensaje.tarjeta() == null ? null : json.writeValueAsString(mensaje.tarjeta()))
                .param("texto", mensaje.texto()).param("fecha", mensaje.fecha())
                .update();
        jdbc.sql("update asistente.conversacion set actualizada = :fecha where id = :id")
                .param("fecha", mensaje.fecha()).param("id", conversacionId)
                .update();
    }

    @Override
    public List<Mensaje> ultimos(long conversacionId, int limite) {
        return jdbc.sql("""
                        select rol, texto, creado, tarjeta from (
                            select id, rol, texto, creado, tarjeta from asistente.mensaje
                             where conversacion_id = :id order by id desc limit :limite) recientes
                        order by id""")
                .param("id", conversacionId).param("limite", limite)
                .query((rs, n) -> new Mensaje(RolMensaje.valueOf(rs.getString("rol")), rs.getString("texto"),
                        HoraLocal.leer(rs, "creado"), tarjeta(rs.getString("tarjeta"))))
                .list();
    }

    @Override
    public boolean reservarMensaje(UsuarioId usuarioId, LocalDate dia, int maximo) {
        if (maximo < 1) return false;
        return jdbc.sql("""
                        insert into asistente.uso_diario (usuario_id, dia, mensajes) values (:usuario, :dia, 1)
                        on conflict (usuario_id, dia) do update set mensajes = asistente.uso_diario.mensajes + 1
                         where asistente.uso_diario.mensajes < :maximo
                        returning mensajes""")
                .param("usuario", usuarioId.valor()).param("dia", dia).param("maximo", maximo)
                .query(Integer.class).optional().isPresent();
    }

    @Override
    public boolean reservarLlamadaAlModelo(LocalDate mes, int maximo) {
        if (maximo < 1) return false;
        return jdbc.sql("""
                        insert into asistente.uso_modelo (mes, llamadas) values (:mes, 1)
                        on conflict (mes) do update set llamadas = asistente.uso_modelo.llamadas + 1
                         where asistente.uso_modelo.llamadas < :maximo
                        returning llamadas""")
                .param("mes", mes).param("maximo", maximo)
                .query(Integer.class).optional().isPresent();
    }

    @Override
    public int mensajesDelDia(UsuarioId usuarioId, LocalDate dia) {
        return jdbc.sql("select coalesce(max(mensajes), 0) from asistente.uso_diario where usuario_id = :usuario and dia = :dia")
                .param("usuario", usuarioId.valor()).param("dia", dia)
                .query(Integer.class).single();
    }

    @Override
    public boolean borrar(UsuarioId usuarioId, long id) {
        return jdbc.sql("delete from asistente.conversacion where id = :id and usuario_id = :usuario")
                .param("id", id).param("usuario", usuarioId.valor())
                .update() > 0;
    }

    @Override
    public int borrarTodas(UsuarioId usuarioId) {
        return jdbc.sql("delete from asistente.conversacion where usuario_id = :usuario")
                .param("usuario", usuarioId.valor())
                .update();
    }

    @Override
    @Transactional
    public int purgar(OffsetDateTime limite, LocalDate diaLimite) {
        var borradas = jdbc.sql("delete from asistente.conversacion where actualizada < :limite")
                .param("limite", limite).update();
        jdbc.sql("delete from asistente.uso_diario where dia < :dia").param("dia", diaLimite).update();
        return borradas;
    }

    private Tarjeta tarjeta(String guardada) {
        return guardada == null ? null : json.readValue(guardada, Tarjeta.class);
    }
}
