package com.projects.kapikua_api.asistente.infrastructure;

import com.projects.kapikua_api.asistente.application.port.out.ConsentimientoAsistente;
import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.shared.Result;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ADR-22, criterio 9: si el modelo tarda más de lo permitido, el cliente recibe enseguida el mensaje de continuidad. */
@SpringBootTest(properties = "kapikua.asistente.espera-modelo=400ms")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class AsistenteModeloLentoIntegracionTest {
    @TestConfiguration
    static class Dobles {
        @Bean
        @Primary
        ConsentimientoAsistente siempreConsentido() {
            return usuario -> Result.ok(true);
        }

        @Bean
        @Primary
        ModeloLenguaje modeloLento() {
            return (historial, espera) -> {
                try {
                    Thread.sleep(30_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return Result.ok(Interpretacion.de(Accion.CONVERSAR));
            };
        }
    }

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Value("${kapikua.jwt.secreto}") String secreto;

    private final long ana = ThreadLocalRandom.current().nextLong(5_000_000L, 6_000_000L);

    @AfterEach
    void limpiar() {
        jdbc.sql("delete from asistente.conversacion where usuario_id = :u").param("u", ana).update();
        jdbc.sql("delete from asistente.uso_diario where usuario_id = :u").param("u", ana).update();
    }

    @Test
    void siElModeloNoRespondeAtiempoElClienteSigueManualmenteYLoDemasFunciona() throws Exception {
        var jwt = Jwts.builder().subject(Long.toString(ana)).claim("rol", "CLIENTE")
                .issuedAt(new Date()).expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8))).compact();
        var cookie = new Cookie("KAPIKUA_SESION", jwt);

        var inicio = System.nanoTime();
        var r = mvc.perform(post("/asistente/mensajes").cookie(cookie).with(csrf()).param("texto", "Hola"))
                .andExpect(status().isServiceUnavailable()).andReturn();
        var tardo = Duration.ofNanos(System.nanoTime() - inicio);

        assertThat(tardo).isLessThan(Duration.ofSeconds(5));
        assertThat(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("Puedes continuar desde las pantallas de Kapikua");
        mvc.perform(get("/asistente").cookie(cookie)).andExpect(status().isOk());
    }
}
