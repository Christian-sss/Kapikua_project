package com.projects.kapikua_api.evaluacion.infrastructure.adapter.in.web;

import com.projects.kapikua_api.evaluacion.application.port.in.ConsultarEvaluacionUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.ConsultarEvaluacionUseCase.NivelCliente;
import com.projects.kapikua_api.evaluacion.application.port.in.EvaluarSolicitudUseCase;
import com.projects.kapikua_api.evaluacion.application.port.in.ResultadoEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.error.ErrorEvaluacion;
import com.projects.kapikua_api.evaluacion.domain.model.AvalCalificado;
import com.projects.kapikua_api.evaluacion.domain.model.CondicionesSugeridas;
import com.projects.kapikua_api.evaluacion.domain.model.Destino;
import com.projects.kapikua_api.evaluacion.domain.model.SolicitudCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La API interna que usa créditos: forma del JSON y códigos de respuesta. */
class EvaluacionInternaControllerTest {
    private final EvaluarSolicitudUseCase evaluar = mock(EvaluarSolicitudUseCase.class);
    private final ConsultarEvaluacionUseCase consultar = mock(ConsultarEvaluacionUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        var transaccion = mock(TransactionTemplate.class);
        when(transaccion.execute(any())).thenAnswer(i ->
                i.<org.springframework.transaction.support.TransactionCallback<?>>getArgument(0).doInTransaction(null));
        mvc = MockMvcBuilders.standaloneSetup(new EvaluacionInternaController(evaluar, consultar, transaccion)).build();
    }

    private static ResultadoEvaluacion resultado() {
        var condiciones = new CondicionesSugeridas(Dinero.de("425"), 8, new BigDecimal("95"), Dinero.de("62.10"), 10);
        return new ResultadoEvaluacion(77L, new UsuarioId(5L), "APTO_CON_AJUSTE", 640, condiciones,
                Optional.of(Dinero.de("850")), "Ajustamos el monto a tu capacidad de pago.",
                OffsetDateTime.parse("2026-12-07T10:15:30-05:00"));
    }

    @Test
    void evaluaLaSolicitudYDevuelveLaRecomendacion() throws Exception {
        when(evaluar.evaluar(new UsuarioId(5L), new SolicitudCredito(Dinero.de("3000"), 8, Destino.CAPITAL_TRABAJO)))
                .thenReturn(Result.ok(resultado()));

        mvc.perform(post("/internal/evaluaciones").contentType(APPLICATION_JSON).content("""
                        {"usuarioId":5,"solicitud":{"monto":{"valor":3000},"cuotas":8,"destino":"CAPITAL_TRABAJO"}}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluacionId").value(77))
                .andExpect(jsonPath("$.usuarioId.valor").value(5))
                .andExpect(jsonPath("$.recomendacion").value("APTO_CON_AJUSTE"))
                .andExpect(jsonPath("$.score").value(640))
                .andExpect(jsonPath("$.condiciones.monto.valor").value(425.0))
                .andExpect(jsonPath("$.condiciones.cuotas").value(8))
                .andExpect(jsonPath("$.condiciones.tea").value(95.0))
                .andExpect(jsonPath("$.condiciones.porcentajeRetencion").value(10))
                .andExpect(jsonPath("$.montoConAval.valor").value(850.0))
                .andExpect(jsonPath("$.motivo").value("Ajustamos el monto a tu capacidad de pago."));
    }

    @Test
    void unaReglaQueNoSeCumpleEsUn422ConSuMensaje() throws Exception {
        when(evaluar.evaluar(any(), any())).thenReturn(Result.err(new ErrorEvaluacion.ConsentimientoFaltante()));

        mvc.perform(post("/internal/evaluaciones").contentType(APPLICATION_JSON).content("""
                        {"usuarioId":5,"solicitud":{"monto":{"valor":1000},"cuotas":8,"destino":"OTRO"}}"""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(new ErrorEvaluacion.ConsentimientoFaltante().mensaje()));
    }

    @Test
    void consultaUnaEvaluacionPorIdOResponde404() throws Exception {
        when(consultar.porId(77L)).thenReturn(Optional.of(resultado()));
        when(consultar.porId(78L)).thenReturn(Optional.empty());

        mvc.perform(get("/internal/evaluaciones/77")).andExpect(status().isOk())
                .andExpect(jsonPath("$.recomendacion").value("APTO_CON_AJUSTE"));
        mvc.perform(get("/internal/evaluaciones/78")).andExpect(status().isNotFound());
    }

    @Test
    void entregaElNivelDelClienteConSuEscalera() throws Exception {
        var nivel = new NivelCliente(1, 4, new BigDecimal("25"), 4, 8, new BigDecimal("95"), 0, 1, true, false,
                null, new ConsultarEvaluacionUseCase.Siguiente(2, new BigDecimal("35"), 12, new BigDecimal("90"), true),
                List.of(new ConsultarEvaluacionUseCase.Escalon(0, new BigDecimal("100"), new BigDecimal("100"), 4,
                        new BigDecimal("95"), true, Dinero.de("150"), Dinero.de("300"), 0)));
        when(consultar.nivel(new UsuarioId(5L))).thenReturn(Result.ok(nivel));

        mvc.perform(get("/internal/clientes/5/nivel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nivel").value(1))
                .andExpect(jsonPath("$.cuotasMinimas").value(4))
                .andExpect(jsonPath("$.maxCuotas").value(8))
                .andExpect(jsonPath("$.tea").value(95.0))
                .andExpect(jsonPath("$.ofreceAval").value(true))
                .andExpect(jsonPath("$.siguiente.nivel").value(2))
                .andExpect(jsonPath("$.escalones[0].topeSinAval.valor").value(150.0));
    }

    @Test
    void sinPoliticaVigenteElNivelEsUn422() throws Exception {
        when(consultar.nivel(any())).thenReturn(Result.err(new ErrorEvaluacion.ParametrosNoDisponibles()));
        mvc.perform(get("/internal/clientes/5/nivel")).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void elAvalQueCalificaResponde204YElQueNoUn422() throws Exception {
        when(evaluar.evaluarAval(new UsuarioId(8L))).thenReturn(Result.ok(mock(AvalCalificado.class)));
        when(evaluar.evaluarAval(new UsuarioId(9L))).thenReturn(Result.err(new ErrorEvaluacion.AvalClasificacionNoNormal()));

        mvc.perform(post("/internal/evaluaciones/aval").contentType(APPLICATION_JSON).content("{\"avalId\":8}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/internal/evaluaciones/aval").contentType(APPLICATION_JSON).content("{\"avalId\":9}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(new ErrorEvaluacion.AvalClasificacionNoNormal().mensaje()));
    }

    @Test
    void entregaLosNivelesDeVariosClientesParaLosReportes() throws Exception {
        when(consultar.niveles(List.of(new UsuarioId(5L), new UsuarioId(7L)))).thenReturn(Map.of(5L, 2, 7L, 1));

        mvc.perform(get("/internal/clientes/niveles").param("ids", "5,7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.5").value(2))
                .andExpect(jsonPath("$.7").value(1));
    }
}
