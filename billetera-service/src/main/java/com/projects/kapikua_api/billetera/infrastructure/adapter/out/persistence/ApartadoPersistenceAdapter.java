package com.projects.kapikua_api.billetera.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.billetera.application.port.out.ApartadoRepositoryPort;
import com.projects.kapikua_api.shared.Dinero;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

/** Tabla billetera.apartado (database/billetera/V2__retencion_activa.sql). La referencia es la clave primaria. */
@Repository
public class ApartadoPersistenceAdapter implements ApartadoRepositoryPort {
    private final JdbcClient jdbc;

    public ApartadoPersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Dinero> porReferencia(String referencia) {
        return jdbc.sql("select monto from billetera.apartado where referencia = :r")
                .param("r", referencia)
                .query((rs, n) -> Dinero.de(rs.getBigDecimal("monto")))
                .optional();
    }

    @Override
    public void registrar(String referencia, Long billeteraId, Tipo tipo, Dinero monto, OffsetDateTime fecha) {
        jdbc.sql("""
                        insert into billetera.apartado (referencia, billetera_id, tipo, monto, fecha)
                        values (:r, :b, :t, :m, :f)""")
                .param("r", referencia).param("b", billeteraId).param("t", tipo.name())
                .param("m", monto.valor()).param("f", fecha)
                .update();
    }
}
