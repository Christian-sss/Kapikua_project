package com.projects.kapikua_api.billetera.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.billetera.application.port.out.RetencionActivaRepositoryPort;
import com.projects.kapikua_api.billetera.domain.model.RetencionActiva;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

/** Tabla billetera.retencion_activa (database/billetera/V2__retencion_activa.sql). */
@Repository
public class RetencionActivaPersistenceAdapter implements RetencionActivaRepositoryPort {
    private final JdbcClient jdbc;

    public RetencionActivaPersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<RetencionActiva> deBilletera(Long billeteraId) {
        return jdbc.sql("select billetera_id, porcentaje, prestamo_id from billetera.retencion_activa where billetera_id = :b")
                .param("b", billeteraId)
                .query((rs, n) -> new RetencionActiva(rs.getLong("billetera_id"), rs.getInt("porcentaje"),
                        rs.getLong("prestamo_id")))
                .optional();
    }

    @Override
    public void configurar(RetencionActiva retencion, OffsetDateTime fecha) {
        jdbc.sql("""
                        insert into billetera.retencion_activa (billetera_id, porcentaje, prestamo_id, fecha)
                        values (:b, :p, :prestamo, :f)
                        on conflict (billetera_id) do update
                        set porcentaje = excluded.porcentaje, prestamo_id = excluded.prestamo_id, fecha = excluded.fecha""")
                .param("b", retencion.billeteraId()).param("p", retencion.porcentaje())
                .param("prestamo", retencion.prestamoId()).param("f", fecha)
                .update();
    }

    @Override
    public boolean desactivar(Long billeteraId, Long prestamoId) {
        return jdbc.sql("delete from billetera.retencion_activa where billetera_id = :b and prestamo_id = :p")
                .param("b", billeteraId).param("p", prestamoId)
                .update() > 0;
    }
}
