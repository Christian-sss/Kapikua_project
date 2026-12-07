package com.projects.kapikua_api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Fase 7: el monolito arranca sin base ni RabbitMQ y sirve los archivos estáticos que usan las páginas de todos. */
@SpringBootTest
@AutoConfigureMockMvc
class ArchivosEstaticosTest {
    @Autowired MockMvc mvc;

    @Test
    void sirveLosEstilosYLosScripts() throws Exception {
        mvc.perform(get("/css/app.css")).andExpect(status().isOk());
        mvc.perform(get("/js/credito-en-vivo.js")).andExpect(status().isOk());
        mvc.perform(get("/js/billetera-en-vivo.js")).andExpect(status().isOk());
        mvc.perform(get("/css/img/logo-kapikua.png")).andExpect(status().isOk());
    }
}
