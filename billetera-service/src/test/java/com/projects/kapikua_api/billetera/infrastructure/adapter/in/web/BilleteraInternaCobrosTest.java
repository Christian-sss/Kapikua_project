package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.application.port.in.ConciliarUseCase;
import com.projects.kapikua_api.billetera.application.port.in.ConsultarBilleteraUseCase;
import com.projects.kapikua_api.billetera.application.port.in.ConsultarCobrosUseCase;
import com.projects.kapikua_api.billetera.application.port.in.EstadoBilleteraUseCase;
import com.projects.kapikua_api.billetera.application.port.in.ResumenBilleteraUseCase;
import com.projects.kapikua_api.billetera.application.port.in.ResumenCobros;
import com.projects.kapikua_api.billetera.application.port.in.SupervisionBilleteraUseCase;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Billetera entrega a evaluacion-service los cobros del cliente: {@code GET /internal/billeteras/usuarios/{id}/cobros}. */
class BilleteraInternaCobrosTest {
    private final ConsultarCobrosUseCase cobros = mock(ConsultarCobrosUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        var controlador = new BilleteraInternaController(mock(SupervisionBilleteraUseCase.class),
                mock(EstadoBilleteraUseCase.class), mock(ConciliarUseCase.class), mock(ConsultarBilleteraUseCase.class),
                cobros, mock(ResumenBilleteraUseCase.class), mock(TransactionTemplate.class), Clock.systemDefaultZone());
        mvc = MockMvcBuilders.standaloneSetup(controlador).build();
    }

    @Test
    void entregaLosCobrosDelPeriodo() throws Exception {
        when(cobros.cobros(new UsuarioId(5L), LocalDate.of(2026, 12, 7), 12)).thenReturn(Optional.of(
                new ResumenCobros(12, Dinero.de("18000"), 12, 60, 15, 200)));

        mvc.perform(get("/internal/billeteras/usuarios/5/cobros").param("fecha", "2026-12-07").param("semanas", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semanas").value(12))
                .andExpect(jsonPath("$.totalCobrado").value(18000.0))
                .andExpect(jsonPath("$.semanasConCobros").value(12))
                .andExpect(jsonPath("$.cantidadCobros").value(60))
                .andExpect(jsonPath("$.pagadoresDistintos").value(15))
                .andExpect(jsonPath("$.diasAntiguedad").value(200));
    }

    @Test
    void sinBilleteraResponde404() throws Exception {
        when(cobros.cobros(new UsuarioId(6L), LocalDate.of(2026, 12, 7), 12)).thenReturn(Optional.empty());

        mvc.perform(get("/internal/billeteras/usuarios/6/cobros").param("fecha", "2026-12-07").param("semanas", "12"))
                .andExpect(status().isNotFound());
    }
}
