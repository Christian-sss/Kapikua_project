package com.projects.kapikua_api.shared.mensajeria;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.UUID;

/** Tabla {@code evento_procesado(id_evento PK, fecha)} de la base de cada servicio. */
public class RegistroEventosProcesados {
    private final JdbcClient jdbc;

    public RegistroEventosProcesados(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return {@code true} si el evento era nuevo y quedó marcado; {@code false} si ya estaba procesado. */
    public boolean marcar(UUID idEvento) {
        return jdbc.sql("INSERT INTO evento_procesado (id_evento, fecha) VALUES (:id, now()) "
                        + "ON CONFLICT (id_evento) DO NOTHING")
                .param("id", idEvento)
                .update() == 1;
    }
}
