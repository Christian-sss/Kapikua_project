package com.projects.kapikua_api.billetera.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.billetera.application.port.out.RetiroRepositoryPort;
import com.projects.kapikua_api.billetera.domain.model.Cci;
import com.projects.kapikua_api.billetera.domain.model.Retiro;
import com.projects.kapikua_api.shared.Dinero;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Lee y guarda retiros con SQL. */
@Repository
public class RetiroPersistenceAdapter implements RetiroRepositoryPort {
    private static final String COLUMNAS = """
            select id, billetera_id, cuenta_destino_id, cci, monto, referencia, referencia_banco, estado, motivo,
                   transaccion_id, fecha, fecha_cierre
            from billetera.retiro""";

    private final JdbcClient jdbc;

    public RetiroPersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Retiro guardar(Retiro r) {
        if (r.getId() == null) {
            var id = jdbc.sql("""
                            insert into billetera.retiro (billetera_id, cuenta_destino_id, cci, monto, referencia, estado, fecha)
                            values (:billetera, :cuenta, :cci, :monto, :referencia, :estado, :fecha)
                            returning id""")
                    .param("billetera", r.getBilleteraId())
                    .param("cuenta", r.getCuentaDestinoId())
                    .param("cci", r.getCci().numero())
                    .param("monto", r.getMonto().valor())
                    .param("referencia", r.getReferencia())
                    .param("estado", r.getEstado())
                    .param("fecha", r.getFecha())
                    .query(Long.class).single();
            return porId(id).orElseThrow();
        }
        jdbc.sql("""
                        update billetera.retiro
                        set referencia_banco = :referenciaBanco, estado = :estado, motivo = :motivo,
                            transaccion_id = :transaccion, fecha_cierre = :cierre
                        where id = :id""")
                .param("referenciaBanco", r.getReferenciaBanco())
                .param("estado", r.getEstado())
                .param("motivo", r.getMotivo())
                .param("transaccion", r.getTransaccionId())
                .param("cierre", r.getFechaCierre())
                .param("id", r.getId())
                .update();
        return r;
    }

    @Override
    public Optional<Retiro> porId(Long retiroId) {
        return jdbc.sql(COLUMNAS + " where id = :id").param("id", retiroId).query(this::aModelo).optional();
    }

    @Override
    public Optional<Retiro> porReferencia(String referencia) {
        return jdbc.sql(COLUMNAS + " where referencia = :referencia").param("referencia", referencia)
                .query(this::aModelo).optional();
    }

    @Override
    public Optional<Retiro> bloquear(Long retiroId) {
        return jdbc.sql(COLUMNAS + " where id = :id for update").param("id", retiroId).query(this::aModelo).optional();
    }

    @Override
    public List<Long> paraConciliar(OffsetDateTime desde, OffsetDateTime hasta) {
        return jdbc.sql("""
                        select id from billetera.retiro
                        where (fecha >= :desde and fecha < :hasta) or estado in ('SOLICITADO', 'EN_PROCESO')
                        order by id""")
                .param("desde", desde).param("hasta", hasta)
                .query(Long.class).list();
    }

    private Retiro aModelo(ResultSet rs, int fila) throws SQLException {
        return Retiro.reconstituir(rs.getLong("id"), rs.getLong("billetera_id"), rs.getLong("cuenta_destino_id"),
                new Cci(rs.getString("cci")), Dinero.de(rs.getBigDecimal("monto")), rs.getString("referencia"),
                rs.getString("referencia_banco"), rs.getString("estado"), rs.getString("motivo"),
                rs.getObject("transaccion_id", Long.class), rs.getObject("fecha", OffsetDateTime.class),
                rs.getObject("fecha_cierre", OffsetDateTime.class));
    }
}
