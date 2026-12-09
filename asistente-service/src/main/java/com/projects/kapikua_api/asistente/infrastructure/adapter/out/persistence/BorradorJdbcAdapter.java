package com.projects.kapikua_api.asistente.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.asistente.application.port.out.BorradorRepositoryPort;
import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.infrastructure.HoraLocal;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Component
class BorradorJdbcAdapter implements BorradorRepositoryPort {
    private final JdbcClient jdbc;

    BorradorJdbcAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void guardar(Borrador b) {
        jdbc.sql("""
                        insert into asistente.borrador (id, usuario_id, accion, monto, cuotas, creado, vence)
                        values (:id, :usuario, :accion, :monto, :cuotas, :creado, :vence)""")
                .param("id", b.id()).param("usuario", b.usuarioId().valor()).param("accion", b.accion().name())
                .param("monto", b.monto()).param("cuotas", b.cuotas())
                .param("creado", b.creado()).param("vence", b.vence())
                .update();
    }

    @Override
    public Optional<Borrador> vigente(UUID id, UsuarioId usuarioId, OffsetDateTime ahora) {
        return jdbc.sql("""
                        select id, usuario_id, accion, monto, cuotas, creado, vence from asistente.borrador
                         where id = :id and usuario_id = :usuario and vence > :ahora""")
                .param("id", id).param("usuario", usuarioId.valor()).param("ahora", ahora)
                .query((rs, n) -> new Borrador(rs.getObject("id", UUID.class), new UsuarioId(rs.getLong("usuario_id")),
                        Accion.valueOf(rs.getString("accion")), rs.getBigDecimal("monto"),
                        (Integer) rs.getObject("cuotas"), HoraLocal.leer(rs, "creado"), HoraLocal.leer(rs, "vence")))
                .optional();
    }

    @Override
    public int purgarVencidosAntesDe(OffsetDateTime limite) {
        return jdbc.sql("delete from asistente.borrador where vence < :limite").param("limite", limite).update();
    }
}
