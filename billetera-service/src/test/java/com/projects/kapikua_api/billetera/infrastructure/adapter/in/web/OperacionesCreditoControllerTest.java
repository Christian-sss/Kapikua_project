package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import com.projects.kapikua_api.billetera.application.port.in.Cargo;
import com.projects.kapikua_api.billetera.application.port.in.OperacionesCreditoUseCase;
import com.projects.kapikua_api.billetera.application.port.in.RetencionUseCase;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.ErrorDominio;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.function.Supplier;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La API interna para créditos: cuerpos, códigos de respuesta y el reintento cuando choca la misma referencia. */
class OperacionesCreditoControllerTest {
    static final UsuarioId ANA = new UsuarioId(5L);
    static final String CARGO = """
            {"usuarioId":5,"monto":30,"usarApartado":10,"exigirTodo":true,"anticipado":false,
             "referencia":"CUO-1","descripcion":"Cuota 1"}""";

    private final OperacionesCreditoUseCase operaciones = mock(OperacionesCreditoUseCase.class);
    private final RetencionUseCase retenciones = mock(RetencionUseCase.class);
    private MockMvc mvc;

    /** Sin base: ejecuta el bloque tal cual (la transacción y sus reintentos se prueban con la base). */
    private static final EjecutorTransaccional DIRECTO = new EjecutorTransaccional() {
        @Override
        public <T> T ejecutar(Supplier<T> bloque) {
            return bloque.get();
        }

        @Override
        public <T, E extends ErrorDominio> Result<T, E> ejecutarResultado(Supplier<Result<T, E>> bloque) {
            return bloque.get();
        }
    };

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.standaloneSetup(new OperacionesCreditoController(operaciones, retenciones, DIRECTO)).build();
    }

    private void cargoDevuelve(Result<Cargo, ErrorBilletera> resultado) {
        when(operaciones.cobrar(eq(ANA), eq(Dinero.de("30")), eq(Dinero.de("10")), anyBoolean(), anyBoolean(),
                eq("CUO-1"), eq("Cuota 1"))).thenReturn(resultado);
    }

    @Test
    void unCargoDevuelveLoCobradoYSiEsNuevo() throws Exception {
        cargoDevuelve(Result.ok(new Cargo(9L, Dinero.de("30"), Dinero.de("10"), true)));
        mvc.perform(post("/internal/cargos").contentType(MediaType.APPLICATION_JSON).content(CARGO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaccionId").value(9))
                .andExpect(jsonPath("$.cobrado").value(30.0))
                .andExpect(jsonPath("$.deApartado").value(10.0))
                .andExpect(jsonPath("$.nuevo").value(true));
    }

    @Test
    void siDosPedidosChocanPorLaReferenciaElSegundoDevuelveLaOperacionDelPrimero() throws Exception {
        when(operaciones.cobrar(eq(ANA), any(), any(), anyBoolean(), anyBoolean(), eq("CUO-1"), any()))
                .thenThrow(new DataIntegrityViolationException("uq referencia"))
                .thenReturn(Result.ok(new Cargo(9L, Dinero.de("30"), Dinero.CERO, false)));
        mvc.perform(post("/internal/cargos").contentType(MediaType.APPLICATION_JSON).content(CARGO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaccionId").value(9))
                .andExpect(jsonPath("$.nuevo").value(false));
    }

    @Test
    void saldoInsuficienteEs422ConSuCodigo() throws Exception {
        cargoDevuelve(Result.err(new ErrorBilletera.SaldoInsuficiente()));
        mvc.perform(post("/internal/cargos").contentType(MediaType.APPLICATION_JSON).content(CARGO))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("BI-07"))
                .andExpect(jsonPath("$.mensaje").value(new ErrorBilletera.SaldoInsuficiente().mensaje()));
    }

    @Test
    void sinBilleteraEs404YUnConflictoPasajeroEs503() throws Exception {
        cargoDevuelve(Result.err(new ErrorBilletera.BilleteraNoEncontrada()));
        mvc.perform(post("/internal/cargos").contentType(MediaType.APPLICATION_JSON).content(CARGO))
                .andExpect(status().isNotFound());
        cargoDevuelve(Result.err(new ErrorBilletera.OperacionConcurrente()));
        mvc.perform(post("/internal/cargos").contentType(MediaType.APPLICATION_JSON).content(CARGO))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void elDesembolsoDevuelveSuTransaccion() throws Exception {
        when(operaciones.acreditarDesembolso(ANA, Dinero.de("800"), "DES-1", "Desembolso")).thenReturn(Result.ok(77L));
        mvc.perform(post("/internal/desembolsos").contentType(MediaType.APPLICATION_JSON).content("""
                        {"usuarioId":5,"monto":800,"referencia":"DES-1","descripcion":"Desembolso"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaccionId").value(77));
    }

    @Test
    void apartarYLiberarDevuelvenElMonto() throws Exception {
        when(operaciones.apartar(ANA, Dinero.de("40"), "APA-1")).thenReturn(Result.ok(Dinero.de("40")));
        when(operaciones.liberarApartado(ANA, Dinero.de("15"), "LIB-1")).thenReturn(Result.ok(Dinero.de("15")));
        mvc.perform(post("/internal/apartados").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":5,\"monto\":40,\"referencia\":\"APA-1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.monto").value(40.0));
        mvc.perform(post("/internal/apartados/liberar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":5,\"monto\":15,\"referencia\":\"LIB-1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.monto").value(15.0));
    }

    @Test
    void elReembolsoAlAvalYLaVerificacionDelIngreso() throws Exception {
        when(operaciones.reembolsarAval(ANA, new UsuarioId(6L), Dinero.de("20"), "REEMB-1", "Reembolso"))
                .thenReturn(Result.ok(new Cargo(12L, Dinero.de("20"), Dinero.CERO, true)));
        mvc.perform(post("/internal/reembolsos-aval").contentType(MediaType.APPLICATION_JSON).content("""
                        {"deudor":5,"aval":6,"monto":20,"referencia":"REEMB-1","descripcion":"Reembolso"}"""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.transaccionId").value(12));

        when(operaciones.verificarIngreso(ANA, Dinero.de("500"))).thenReturn(Result.ok());
        mvc.perform(get("/internal/billeteras/5/verificar-ingreso").param("monto", "500"))
                .andExpect(status().isNoContent());
        when(operaciones.verificarIngreso(ANA, Dinero.de("99999"))).thenReturn(Result.err(new ErrorBilletera.BilleteraBloqueada()));
        mvc.perform(get("/internal/billeteras/5/verificar-ingreso").param("monto", "99999"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.codigo").value("BI-02"));
    }

    @Test
    void configurarYDesactivarLaRetencion() throws Exception {
        when(retenciones.configurar(ANA, 10, 9L)).thenReturn(Result.ok());
        when(retenciones.desactivar(ANA, 9L)).thenReturn(Result.ok());
        mvc.perform(post("/internal/retenciones/configurar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":5,\"porcentaje\":10,\"prestamoId\":9}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/internal/retenciones/desactivar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":5,\"prestamoId\":9}"))
                .andExpect(status().isNoContent());
        verify(retenciones).configurar(ANA, 10, 9L);
        verify(retenciones).desactivar(ANA, 9L);
    }
}
