package com.projects.kapikua_api.billetera.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.billetera.application.port.out.CuentaDestinoRepositoryPort;
import com.projects.kapikua_api.billetera.domain.model.Cci;
import com.projects.kapikua_api.billetera.domain.model.CuentaDestino;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

/** Cuenta de destino vigente de cada billetera (una por billetera). */
@Repository
public class CuentaDestinoPersistenceAdapter implements CuentaDestinoRepositoryPort {
    private final JdbcClient jdbc;

    public CuentaDestinoPersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<CuentaDestino> deBilletera(Long billeteraId) {
        return jdbc.sql("""
                        select id, billetera_id, cci, banco, titular, fecha_registro
                        from billetera.cuenta_destino where billetera_id = :billetera""")
                .param("billetera", billeteraId)
                .query((rs, n) -> new CuentaDestino(rs.getLong("id"), rs.getLong("billetera_id"),
                        new Cci(rs.getString("cci")), rs.getString("banco"), rs.getString("titular"),
                        rs.getObject("fecha_registro", OffsetDateTime.class)))
                .optional();
    }

    /** Si la billetera ya tenía cuenta, la reemplaza en la misma fila: los retiros anteriores guardan su CCI. */
    @Override
    public CuentaDestino guardar(CuentaDestino c) {
        var id = jdbc.sql("""
                        insert into billetera.cuenta_destino (billetera_id, cci, banco, titular, fecha_registro)
                        values (:billetera, :cci, :banco, :titular, :fecha)
                        on conflict (billetera_id) do update
                        set cci = excluded.cci, banco = excluded.banco, titular = excluded.titular,
                            fecha_registro = excluded.fecha_registro
                        returning id""")
                .param("billetera", c.billeteraId())
                .param("cci", c.cci().numero())
                .param("banco", c.banco())
                .param("titular", c.titular())
                .param("fecha", c.fechaRegistro())
                .query(Long.class).single();
        return c.conId(id);
    }
}
