package com.projects.kapikua_api.identidad.application.service;

import com.projects.kapikua_api.identidad.application.port.in.SesionEmitida;
import com.projects.kapikua_api.identidad.application.port.in.UsuarioSesion;
import com.projects.kapikua_api.identidad.application.port.out.CifradorContrasenaPort;
import com.projects.kapikua_api.identidad.application.port.out.EmisorTokenPort;
import com.projects.kapikua_api.identidad.application.port.out.UsuarioRepositoryPort;
import com.projects.kapikua_api.identidad.domain.error.AutenticacionError;
import com.projects.kapikua_api.identidad.domain.model.DatosRegistroUsuario;
import com.projects.kapikua_api.identidad.domain.model.IdentidadVerificada;
import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.identidad.domain.model.Usuario;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AutenticacionServiceTest {
    private final List<Usuario> registrados = new ArrayList<>();
    private final UsuarioRepositoryPort usuarios = mock(UsuarioRepositoryPort.class);
    private final EmisorTokenPort jwt = mock(EmisorTokenPort.class);
    private final CifradorFalso cifrador = new CifradorFalso();
    private AutenticacionService servicio;

    @BeforeEach
    void preparar() throws Exception {
        registrados.add(usuario(1L, "45678912", "ana@gmail.com", "Kapikua2026", true));
        registrados.add(usuario(2L, "11223344", "inactivo@gmail.com", "Kapikua2026", false));
        when(usuarios.porCorreoODni(anyString())).thenAnswer(i -> buscar(i.getArgument(0)));
        when(jwt.emitir(any(), any(), any())).thenAnswer(i ->
                "token-" + i.<UsuarioId>getArgument(0).valor() + "-" + i.getArgument(1));
        servicio = new AutenticacionService(usuarios, cifrador, jwt);
        cifrador.comparaciones = 0;
    }

    private Optional<Usuario> buscar(String v) {
        return registrados.stream().filter(u -> u.getCorreo().equals(v.toLowerCase()) || u.getDni().equals(v)).findFirst();
    }

    @Test
    void ingresaConCorreoYRecibeTokenConSuRol() {
        var sesion = ok(servicio.autenticar("ana@gmail.com", "Kapikua2026"));

        assertThat(sesion.usuarioId()).isEqualTo(new UsuarioId(1L));
        assertThat(sesion.rol()).isEqualTo(Rol.CLIENTE);
        assertThat(sesion.token()).isEqualTo("token-1-CLIENTE");
    }

    @Test
    void ingresaConDni() {
        assertThat(ok(servicio.autenticar("45678912", "Kapikua2026")).usuarioId()).isEqualTo(new UsuarioId(1L));
    }

    @Test
    void contrasenaIncorrectaYUsuarioInexistenteDanElMismoError() {
        assertThat(err(servicio.autenticar("ana@gmail.com", "otraClave1")))
                .isInstanceOf(AutenticacionError.CredencialesInvalidas.class);
        assertThat(err(servicio.autenticar("nadie@gmail.com", "Kapikua2026")))
                .isInstanceOf(AutenticacionError.CredencialesInvalidas.class);
    }

    @Test
    void conUsuarioInexistenteIgualComparaLaContrasena() {
        servicio.autenticar("nadie@gmail.com", "Kapikua2026");
        assertThat(cifrador.comparaciones).isEqualTo(1);
    }

    @Test
    void usuarioInactivoSoloSeInformaConLaContrasenaCorrecta() {
        assertThat(err(servicio.autenticar("inactivo@gmail.com", "Kapikua2026")))
                .isInstanceOf(AutenticacionError.UsuarioInactivo.class);
        assertThat(err(servicio.autenticar("inactivo@gmail.com", "malaClave1")))
                .isInstanceOf(AutenticacionError.CredencialesInvalidas.class);
    }

    @Test
    void usuarioVacioEsCredencialInvalida() {
        assertThat(err(servicio.autenticar("  ", "Kapikua2026")))
                .isInstanceOf(AutenticacionError.CredencialesInvalidas.class);
    }

    @Test
    void laSesionDeUnTokenTomaElRolYLosNombresDeLaBaseYSoloSiElUsuarioSigueActivo() {
        when(usuarios.porId(any())).thenAnswer(i -> registrados.stream()
                .filter(u -> u.usuarioId().equals(i.getArgument(0))).findFirst());
        when(jwt.leer("token-ana")).thenReturn(Optional.of(new UsuarioId(1L)));
        when(jwt.leer("token-inactivo")).thenReturn(Optional.of(new UsuarioId(2L)));
        when(jwt.leer("token-de-nadie")).thenReturn(Optional.of(new UsuarioId(99L)));
        when(jwt.leer("basura")).thenReturn(Optional.empty());

        assertThat(servicio.validar("token-ana")).contains(new UsuarioSesion(new UsuarioId(1L), Rol.CLIENTE, "Ana"));
        assertThat(servicio.validar("token-inactivo")).isEmpty();
        assertThat(servicio.validar("token-de-nadie")).isEmpty();
        assertThat(servicio.validar("basura")).isEmpty();
    }

    @Test
    void renovarEmiteUnTokenNuevoConLaVigenciaDelEmisor() {
        when(jwt.vigencia()).thenReturn(java.time.Duration.ofMinutes(15));

        var sesion = servicio.renovar(new UsuarioSesion(new UsuarioId(1L), Rol.ADMINISTRADOR, "Ana"));

        assertThat(sesion.token()).isEqualTo("token-1-ADMINISTRADOR");
        assertThat(sesion.vigencia()).isEqualTo(java.time.Duration.ofMinutes(15));
        assertThat(sesion.toString()).doesNotContain("token-1");
    }

    private static SesionEmitida ok(Result<SesionEmitida, AutenticacionError> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<SesionEmitida, AutenticacionError>) r).valor();
    }

    private static AutenticacionError err(Result<SesionEmitida, AutenticacionError> r) {
        assertThat(r).isInstanceOf(Result.Err.class);
        return ((Result.Err<SesionEmitida, AutenticacionError>) r).error();
    }

    private Usuario usuario(Long id, String dni, String correo, String clave, boolean activo) throws Exception {
        var datos = new DatosRegistroUsuario(dni, correo, "945678912", LocalDate.of(1990, 1, 1));
        var r = Usuario.registrar(datos, cifrador.cifrar(clave), Optional.of(new IdentidadVerificada("Ana", "Quispe")), false, "1.0",
                OffsetDateTime.of(2026, 11, 9, 10, 0, 0, 0, ZoneOffset.ofHours(-5)));
        var u = ((Result.Ok<Usuario, ?>) r).valor();
        asignar(u, "id", id);
        asignar(u, "activo", activo);
        return u;
    }

    private static void asignar(Object objeto, String campo, Object valor) throws Exception {
        Field f = Usuario.class.getDeclaredField(campo);
        f.setAccessible(true);
        f.set(objeto, valor);
    }

    private static class CifradorFalso implements CifradorContrasenaPort {
        int comparaciones;
        public String cifrar(String clave) { return "hash:" + clave; }
        public boolean coincide(String clave, String hash) { comparaciones++; return hash.equals("hash:" + clave); }
    }
}
