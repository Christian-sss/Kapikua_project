package com.projects.kapikua_api.identidad.infrastructure.adapter.in.web;

import com.projects.kapikua_api.identidad.application.port.in.ConsultarConsentimientosUseCase;
import com.projects.kapikua_api.identidad.application.port.in.ConsultarGarantiasAvalUseCase;
import com.projects.kapikua_api.identidad.application.port.in.ConsultarUsuarioUseCase;
import com.projects.kapikua_api.identidad.application.port.in.GenerarCodigoUseCase;
import com.projects.kapikua_api.identidad.application.port.in.OtorgarConsentimientoUseCase;
import com.projects.kapikua_api.identidad.application.port.in.ValidarCodigoUseCase;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.DatosIdentidad;
import com.projects.kapikua_api.shared.identidad.ResumenUsuario;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.CodigoError;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.Proposito;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Las rutas /internal de identidad: forma de las respuestas que esperan los demás servicios. */
class ApiInternaTest {
    private static final UsuarioId ANA = new UsuarioId(5L);

    private final ConsultarUsuarioUseCase identidad = mock(ConsultarUsuarioUseCase.class);
    private final ConsultarConsentimientosUseCase consultas = mock(ConsultarConsentimientosUseCase.class);
    private final OtorgarConsentimientoUseCase consentimientos = mock(OtorgarConsentimientoUseCase.class);
    private final ConsultarGarantiasAvalUseCase garantias = mock(ConsultarGarantiasAvalUseCase.class);
    private final GenerarCodigoUseCase generador = mock(GenerarCodigoUseCase.class);
    private final ValidarCodigoUseCase codigos = mock(ValidarCodigoUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.standaloneSetup(new IdentidadInternaController(identidad),
                new ConsentimientosInternosController(consultas, consentimientos, garantias),
                new OtpInternoController(generador, codigos)).build();
    }

    @Test
    void elUsuarioSeEntregaConSuDniYSuVersionEnmascarada() throws Exception {
        when(identidad.porId(ANA)).thenReturn(Optional.of(new DatosIdentidad(ANA, "12345678", "Ana", "Quispe",
                "a@b.pe", "****5678", true, true)));

        mvc.perform(get("/internal/usuarios/5")).andExpect(status().isOk())
                .andExpect(jsonPath("$.dni").value("12345678")).andExpect(jsonPath("$.dniEnmascarado").value("****5678"))
                .andExpect(jsonPath("$.usuarioId.valor").value(5));
        mvc.perform(get("/internal/usuarios/9")).andExpect(status().isNotFound());
    }

    @Test
    void losResumenesParaReportesNuncaTraenElDniCompleto() throws Exception {
        var fecha = OffsetDateTime.parse("2026-12-01T10:00:00-05:00");
        when(identidad.resumenes(List.of(5L, 7L))).thenReturn(List.of(new ResumenUsuario(5L, "****5678", "Ana Quispe", fecha, true)));
        when(identidad.clientesRegistrados(any(), any())).thenReturn(List.of(new ResumenUsuario(5L, "****5678", "Ana Quispe", fecha, true)));

        mvc.perform(get("/internal/usuarios").param("ids", "5,7")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dniEnmascarado").value("****5678")).andExpect(jsonPath("$[0].dni").doesNotExist());
        mvc.perform(get("/internal/reportes/clientes").param("desde", "2026-12-01T00:00:00-05:00")
                        .param("hasta", "2027-01-01T00:00:00-05:00"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].nombre").value("Ana Quispe"));
    }

    @Test
    void losConsentimientosVigentesYLaGarantiaDelAval() throws Exception {
        when(consultas.consentimientosVigentes(ANA)).thenReturn(Optional.of(EnumSet.of(
                TipoConsentimiento.TERMINOS_SERVICIO, TipoConsentimiento.GARANTIA_AVAL)));
        when(garantias.garantiaAvalVigente(ANA)).thenReturn(Optional.of(true));
        when(garantias.garantiaAvalVigente(new UsuarioId(6L))).thenReturn(Optional.of(false));

        mvc.perform(get("/internal/consentimientos/5")).andExpect(status().isOk())
                .andExpect(jsonPath("$.vigentes.length()").value(2));
        mvc.perform(get("/internal/garantias-aval/5")).andExpect(jsonPath("$.vigente").value(true));
        mvc.perform(get("/internal/garantias-aval/6")).andExpect(jsonPath("$.vigente").value(false));
        mvc.perform(get("/internal/garantias-aval/9")).andExpect(status().isNotFound());
        mvc.perform(get("/internal/consentimientos/9")).andExpect(status().isNotFound());
    }

    @Test
    void otorgarUnConsentimientoPasaPorElServicioDeConsentimientos() throws Exception {
        when(consentimientos.otorgar(ANA, TipoConsentimiento.GARANTIA_AVAL)).thenReturn(true);

        mvc.perform(post("/internal/consentimientos/5").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tipo\":\"GARANTIA_AVAL\"}")).andExpect(status().isNoContent());
        verify(consentimientos).otorgar(ANA, TipoConsentimiento.GARANTIA_AVAL);
        mvc.perform(post("/internal/consentimientos/9").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tipo\":\"GARANTIA_AVAL\"}")).andExpect(status().isNotFound());
    }

    @Test
    void generarUnCodigoDevuelveSoloElCodigo() throws Exception {
        when(generador.generar(ANA, Proposito.TRANSFERENCIA, "det")).thenReturn("123456");

        mvc.perform(post("/internal/otp").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":5,\"proposito\":\"TRANSFERENCIA\",\"detalle\":\"det\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.codigo").value("123456"));
    }

    @Test
    void validarDevuelve204SiElCodigoEsCorrectoY422ConElCodigoDeErrorSiNo() throws Exception {
        when(codigos.validar(eq(ANA), eq(Proposito.RETIRO), eq("det"), eq("111111"))).thenReturn(Result.ok());
        when(codigos.validar(eq(ANA), eq(Proposito.RETIRO), eq("det"), eq("000000")))
                .thenReturn(Result.err(new CodigoError.Invalido()));
        when(codigos.validar(eq(ANA), eq(Proposito.RETIRO), eq("det"), eq("222222")))
                .thenReturn(Result.err(new CodigoError.Vencido()));
        var cuerpo = "{\"usuarioId\":5,\"proposito\":\"RETIRO\",\"detalle\":\"det\",\"codigo\":\"%s\"}";

        mvc.perform(post("/internal/otp/validar").contentType(MediaType.APPLICATION_JSON).content(cuerpo.formatted("111111")))
                .andExpect(status().isNoContent());
        mvc.perform(post("/internal/otp/validar").contentType(MediaType.APPLICATION_JSON).content(cuerpo.formatted("000000")))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.codigo").value("CO-01"));
        mvc.perform(post("/internal/otp/validar").contentType(MediaType.APPLICATION_JSON).content(cuerpo.formatted("222222")))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.codigo").value("CO-02"));
    }
}
