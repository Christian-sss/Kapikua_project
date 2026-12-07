package com.projects.kapikua_api.shared.infrastructure;

import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import com.projects.kapikua_api.shared.mensajeria.RegistroEventosProcesados;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** Consumidores idempotentes: tabla evento_procesado de la base de credito-service (database/comun/evento_procesado.sql). */
@Configuration
class IdempotenciaConfig {
    @Bean
    RegistroEventosProcesados registroEventosProcesados(JdbcClient jdbc) {
        return new RegistroEventosProcesados(jdbc);
    }

    @Bean
    ConsumoIdempotente consumoIdempotente(RegistroEventosProcesados registro, TransactionTemplate transaccion) {
        return new ConsumoIdempotente(registro, transaccion);
    }
}
