package com.projects.kapikua_api.billetera.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.billetera.application.port.out.BandejaSalidaPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Bandeja de salida (ADR-03) con SQL. tomar usa FOR UPDATE SKIP LOCKED para que dos despachadores no se crucen. */
@Repository
public class BandejaSalidaPersistenceAdapter implements BandejaSalidaPort {
    private static final int MAXIMO_ERROR = 255;

    private final JdbcClient jdbc;

    public BandejaSalidaPersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void encolar(Long retiroId, OffsetDateTime ahora) {
        jdbc.sql("""
                        insert into billetera.bandeja_salida (retiro_id, proximo_intento, fecha)
                        values (:retiro, :ahora, :ahora)""")
                .param("retiro", retiroId)
                .param("ahora", ahora)
                .update();
    }

    @Override
    public List<Long> listas(OffsetDateTime ahora, int limite) {
        return jdbc.sql("""
                        select id from billetera.bandeja_salida
                        where estado = 'PENDIENTE' and proximo_intento <= :ahora
                        order by proximo_intento, id limit :limite""")
                .param("ahora", ahora)
                .param("limite", limite)
                .query(Long.class).list();
    }

    @Override
    public Optional<Orden> tomar(Long ordenId) {
        return jdbc.sql("""
                        select id, retiro_id, intentos from billetera.bandeja_salida
                        where id = :id and estado = 'PENDIENTE'
                        for update skip locked""")
                .param("id", ordenId)
                .query((rs, n) -> new Orden(rs.getLong("id"), rs.getLong("retiro_id"), rs.getInt("intentos")))
                .optional();
    }

    @Override
    public void marcarEnviada(Long ordenId) {
        cambiar(ordenId, "ENVIADA", null);
    }

    @Override
    public void marcarFallida(Long ordenId, String error) {
        cambiar(ordenId, "FALLIDA", error);
    }

    @Override
    public void reprogramar(Long ordenId, int intentos, OffsetDateTime proximoIntento, String error) {
        jdbc.sql("""
                        update billetera.bandeja_salida
                        set intentos = :intentos, proximo_intento = :proximo, ultimo_error = :error
                        where id = :id""")
                .param("intentos", intentos)
                .param("proximo", proximoIntento)
                .param("error", recortar(error))
                .param("id", ordenId)
                .update();
    }

    private void cambiar(Long ordenId, String estado, String error) {
        jdbc.sql("""
                        update billetera.bandeja_salida
                        set estado = :estado, intentos = intentos + 1, ultimo_error = coalesce(cast(:error as varchar), ultimo_error)
                        where id = :id""")
                .param("estado", estado)
                .param("error", recortar(error))
                .param("id", ordenId)
                .update();
    }

    private static String recortar(String texto) {
        return texto == null ? null : texto.substring(0, Math.min(MAXIMO_ERROR, texto.length()));
    }
}
