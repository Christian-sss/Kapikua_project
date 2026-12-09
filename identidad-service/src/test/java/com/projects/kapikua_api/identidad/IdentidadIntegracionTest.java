package com.projects.kapikua_api.identidad;

import com.projects.kapikua_api.identidad.application.port.in.SesionEmitida;
import com.projects.kapikua_api.identidad.application.port.in.SolicitudRegistro;
import com.projects.kapikua_api.identidad.application.port.out.CelularDisponiblePort;
import com.projects.kapikua_api.identidad.application.port.out.GarantiasAvalPort;
import com.projects.kapikua_api.identidad.domain.model.Rol;
import com.projects.kapikua_api.identidad.domain.error.ConsentimientoError;
import com.projects.kapikua_api.identidad.domain.error.RegistroError;
import com.projects.kapikua_api.identidad.application.service.AutenticacionService;
import com.projects.kapikua_api.identidad.application.service.ConsentimientoService;
import com.projects.kapikua_api.identidad.application.service.IdentidadService;
import com.projects.kapikua_api.identidad.application.service.RegistroService;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.UsuarioRegistrado;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import com.projects.kapikua_api.shared.puerto.PublicadorEventos;
import com.projects.kapikua_api.shared.seguridad.ValidadorJwt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Identidad contra su propia base (script database/identidad/V1__base.sql). Billetera y créditos ya no están en este
 * proceso: sus respuestas (celular ocupado, aval con préstamo) se simulan, y los eventos que identidad publica se
 * recogen en una lista en lugar de ir a RabbitMQ.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "KAPIKUA_DB_PRUEBAS", matches = "jdbc:postgresql:.+")
class IdentidadIntegracionTest {
    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", () -> System.getenv("KAPIKUA_DB_PRUEBAS"));
    }

    static final Set<String> CELULARES_OCUPADOS = ConcurrentHashMap.newKeySet();
    static final Set<Long> AVALES_CON_PRESTAMO = ConcurrentHashMap.newKeySet();
    static final List<Object> PUBLICADOS = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class Dobles {
        @Bean @Primary
        CelularDisponiblePort celularDisponible() {
            return celular -> !CELULARES_OCUPADOS.contains(celular);
        }

        @Bean @Primary
        GarantiasAvalPort garantiasAval() {
            return usuarioId -> AVALES_CON_PRESTAMO.contains(usuarioId.valor());
        }

        @Bean @Primary
        PublicadorEventos publicador() {
            return PUBLICADOS::add;
        }
    }

    @Autowired RegistroService registro;
    @Autowired AutenticacionService autenticacion;
    @Autowired ConsentimientoService consentimientos;
    @Autowired IdentidadService identidad;
    @Value("${kapikua.jwt.secreto}") String secretoJwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;

    private record Registro(UsuarioId id, String dni, String correo, String celular) {}

    private SolicitudRegistro formulario(String dni, String correo, String celular, String negocio) {
        return new SolicitudRegistro(dni, LocalDate.of(1990, 1, 1), null, null, correo, celular, negocio, "Kapikua2026", true);
    }

    private Registro registrar(String negocio) {
        var r = ThreadLocalRandom.current();
        String dni;
        do { dni = String.valueOf(10_000_000 + r.nextInt(89_999_999)); } while (dni.endsWith("666"));
        var celular = "9" + (10_000_000 + r.nextInt(89_999_999));
        var correo = "i" + dni + "@outlook.com";
        var resultado = registro.registrar(formulario(dni, correo, celular, negocio));
        assertThat(resultado).isInstanceOf(Result.Ok.class);
        return new Registro(((Result.Ok<UsuarioId, RegistroError>) resultado).valor(), dni, correo, celular);
    }

    private static RegistroError error(Result<UsuarioId, RegistroError> r) {
        return ((Result.Err<UsuarioId, RegistroError>) r).error();
    }

    @Test
    void registrarGuardaElUsuarioConSusTerminosYPublicaUsuarioRegistrado() {
        var ana = registrar("Bodega Ana");

        assertThat(identidad.porId(ana.id())).hasValueSatisfying(d -> {
            assertThat(d.dni()).isEqualTo(ana.dni());
            assertThat(d.dniEnmascarado()).isEqualTo("****" + ana.dni().substring(4));
            assertThat(d.identidadValidada()).isTrue();
        });
        assertThat(consentimientos.consentimientosVigentes(ana.id())).contains(Set.of(TipoConsentimiento.TERMINOS_SERVICIO));
        var evento = PUBLICADOS.stream().filter(UsuarioRegistrado.class::isInstance).map(UsuarioRegistrado.class::cast)
                .filter(e -> e.usuarioId().equals(ana.id())).findFirst().orElseThrow();
        assertThat(evento.celular()).isEqualTo(ana.celular());
        assertThat(evento.nombreNegocio()).isEqualTo("Bodega Ana");
        assertThat(evento.idEvento()).isNotNull();
    }

    @Test
    void unCelularQueYaTieneBilleteraNoSeRegistraNiPublicaNada() {
        CELULARES_OCUPADOS.add("955500001");
        var antes = PUBLICADOS.size();

        var r = registro.registrar(formulario("45612378", "otra@outlook.com", "955500001", null));

        assertThat(error(r)).isInstanceOf(RegistroError.CelularDuplicado.class);
        assertThat(jdbc.queryForObject("select count(*) from identidad.usuario where dni = '45612378'", Integer.class)).isZero();
        assertThat(PUBLICADOS).hasSize(antes);
    }

    @Test
    void noSeRegistraUnUsuarioSinCelular() {
        var r = registro.registrar(formulario("73982462", "registro.sin.celular@outlook.com", null, null));
        assertThat(r).isEqualTo(Result.err(new RegistroError.DatoInvalido("celular")));
    }

    @Test
    void elInicioDeSesionEmiteUnJwtConRolYNombresQueLosDemasServiciosValidan() {
        var ana = registrar(null);

        var sesion = ((Result.Ok<SesionEmitida, ?>) autenticacion
                .autenticar(ana.correo(), "Kapikua2026")).valor();

        assertThat(sesion.rol()).isEqualTo(Rol.CLIENTE);
        // Los demás servicios validan con la misma clave: identidad solo emite.
        var validada = new ValidadorJwt(secretoJwt, clock).validar(sesion.token()).orElseThrow();
        assertThat(validada.usuarioId()).isEqualTo(ana.id());
        assertThat(validada.rol()).isEqualTo("CLIENTE");
        assertThat(validada.nombres()).startsWith("Cliente");
        assertThat(autenticacion.autenticar(ana.correo(), "incorrecta")).isInstanceOf(Result.Err.class);
    }

    @Test
    void losConsentimientosSeOtorganYLaGarantiaDelAvalNoSeRevocaMientrasRespaldaUnPrestamo() {
        var aval = registrar(null);
        assertThat(consentimientos.consentimientoVigente(aval.id(), TipoConsentimiento.GARANTIA_AVAL)).isFalse();

        assertThat(consentimientos.otorgar(aval.id(), TipoConsentimiento.GARANTIA_AVAL)).isTrue();
        assertThat(consentimientos.otorgar(new UsuarioId(999_999_999L), TipoConsentimiento.GARANTIA_AVAL)).isFalse();
        assertThat(consentimientos.consentimientosVigentes(aval.id()).orElseThrow())
                .containsExactlyInAnyOrder(TipoConsentimiento.TERMINOS_SERVICIO, TipoConsentimiento.GARANTIA_AVAL);

        AVALES_CON_PRESTAMO.add(aval.id().valor());
        assertThat(((Result.Err<Void, ConsentimientoError>) consentimientos.revocar(aval.id(), TipoConsentimiento.GARANTIA_AVAL)).error())
                .isInstanceOf(ConsentimientoError.GarantiaActiva.class);
        assertThat(consentimientos.consentimientoVigente(aval.id(), TipoConsentimiento.GARANTIA_AVAL)).isTrue();

        AVALES_CON_PRESTAMO.remove(aval.id().valor());
        assertThat(consentimientos.revocar(aval.id(), TipoConsentimiento.GARANTIA_AVAL)).isInstanceOf(Result.Ok.class);
        assertThat(consentimientos.consentimientoVigente(aval.id(), TipoConsentimiento.GARANTIA_AVAL)).isFalse();
    }

    @Test
    void losResumenesDeReporteLlevanElDniEnmascaradoYElPeriodoFiltraPorRegistro() {
        var ana = registrar(null);

        var resumenes = identidad.resumenes(List.of(ana.id().valor(), 999_999_999L));
        assertThat(resumenes).singleElement().satisfies(r -> {
            assertThat(r.dniEnmascarado()).isEqualTo("****" + ana.dni().substring(4));
            assertThat(r.nombre()).startsWith("Cliente ");
            assertThat(r.activo()).isTrue();
        });

        var ahora = OffsetDateTime.now(clock);
        assertThat(identidad.clientesRegistrados(ahora.minusHours(1), ahora.plusHours(1)))
                .extracting(r -> r.id()).contains(ana.id().valor());
        assertThat(identidad.clientesRegistrados(ahora.minusDays(10), ahora.minusDays(9))).extracting(r -> r.id())
                .doesNotContain(ana.id().valor());
    }
}
