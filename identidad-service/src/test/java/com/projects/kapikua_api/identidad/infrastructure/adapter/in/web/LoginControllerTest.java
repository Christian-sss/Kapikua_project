package com.projects.kapikua_api.identidad.infrastructure.adapter.in.web;

import com.projects.kapikua_api.identidad.application.port.in.CaptchaGenerado;
import com.projects.kapikua_api.identidad.application.port.in.GenerarCaptchaUseCase;
import com.projects.kapikua_api.identidad.application.port.in.IniciarSesionUseCase;
import com.projects.kapikua_api.identidad.application.port.in.ResolverCaptchaUseCase;
import com.projects.kapikua_api.identidad.domain.error.AutenticacionError;
import com.projects.kapikua_api.shared.Result;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class LoginControllerTest {
    /** Captcha de prueba: acepta solo la respuesta "ok" y cuenta los retos que entrega. */
    private int entregados;
    private final GenerarCaptchaUseCase captchas = () -> {
        entregados++;
        return new CaptchaGenerado("reto-" + entregados, "imagen");
    };
    private final ResolverCaptchaUseCase captcha = (id, respuesta) -> "ok".equals(respuesta);

    private final AtomicInteger intentos = new AtomicInteger();
    private final IniciarSesionUseCase credencialesMalas = (usuario, contrasena) -> {
        intentos.incrementAndGet();
        return Result.err(new AutenticacionError.CredencialesInvalidas());
    };

    private final LoginController controlador = new LoginController(credencialesMalas, captchas, captcha, null);

    @Test
    void elFormularioSiempreLlevaUnCaptchaNuevo() {
        var modelo = new ExtendedModelMap();
        assertThat(controlador.formulario(null, null, null, modelo)).isEqualTo("identidad/login");
        assertThat(modelo.get("captcha")).isEqualTo(new CaptchaGenerado("reto-1", "imagen"));
    }

    @Test
    void conElCaptchaEquivocadoNoSePruebanLasCredenciales() {
        var modelo = new ExtendedModelMap();
        var vista = controlador.ingresar("ana@kapikua.pe", "clave", "reto-0", "12345", modelo, null, null);

        assertThat(vista).isEqualTo("identidad/login");
        assertThat(intentos).hasValue(0);
        assertThat(modelo.get("error")).isEqualTo(LoginController.CAPTCHA_INCORRECTO);
        assertThat(modelo.get("usuario")).isEqualTo("ana@kapikua.pe");
        assertThat(modelo.get("captcha")).isEqualTo(new CaptchaGenerado("reto-1", "imagen"));
    }

    @Test
    void sinCaptchaTampocoSePruebanLasCredenciales() {
        var modelo = new ExtendedModelMap();
        controlador.ingresar("ana@kapikua.pe", "clave", null, null, modelo, null, null);
        assertThat(intentos).hasValue(0);
        assertThat(modelo.get("error")).isEqualTo(LoginController.CAPTCHA_INCORRECTO);
    }

    @Test
    void conElCaptchaCorrectoYCredencialesMalasSePideOtroCaptcha() {
        var modelo = new ExtendedModelMap();
        var vista = controlador.ingresar("ana@kapikua.pe", "mala", "reto-0", "ok", modelo, null, null);

        assertThat(vista).isEqualTo("identidad/login");
        assertThat(intentos).hasValue(1);
        assertThat(modelo.get("error")).isEqualTo(new AutenticacionError.CredencialesInvalidas().mensaje());
        assertThat(modelo.get("captcha")).isEqualTo(new CaptchaGenerado("reto-1", "imagen"));
    }
}
