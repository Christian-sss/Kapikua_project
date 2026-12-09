package com.projects.kapikua_api.asistente.application;

import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import com.projects.kapikua_api.asistente.application.service.ConversarService;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-22, fase 4: tope mensual de costos, datos minimizados hacia el proveedor y métricas sin contenido. */
class ControlesDelModeloTest {
    private static final UsuarioId ANA = new UsuarioId(10L);

    private final RepositorioEnMemoria repositorio = new RepositorioEnMemoria();
    private final MetricasDePrueba metricas = new MetricasDePrueba();
    private final RelojMutable reloj = new RelojMutable();
    private final List<List<Mensaje>> enviadoAlProveedor = new ArrayList<>();
    private final ModeloLenguaje modelo = (historial, espera) -> {
        enviadoAlProveedor.add(historial);
        return Result.ok(Interpretacion.de(Accion.CONVERSAR));
    };

    private ConversarService servicio(int tope) {
        return new ConversarService(u -> Result.ok(true), repositorio, modelo, new DatosDePrueba(), new BorradoresEnMemoria(),
                metricas, reloj, 30, tope, Duration.ofSeconds(2), 90);
    }

    @Test
    void alLlegarAlTopeMensualNoSeLlamaAlProveedorYElClienteSigueManualmente() {
        var servicio = servicio(2);
        assertThat(servicio.enviar(ANA, null, "uno").esOk()).isTrue();
        assertThat(servicio.enviar(ANA, null, "dos").esOk()).isTrue();

        var r = servicio.enviar(ANA, null, "tres");
        assertThat(((Result.Err<?, ErrorAsistente>) r).error()).isInstanceOf(ErrorAsistente.PresupuestoMensualAgotado.class);
        assertThat(enviadoAlProveedor).hasSize(2);
        assertThat(metricas.rechazos).containsExactly("presupuesto_mensual");
    }

    @Test
    void elTopeSeReiniciaAlCambiarDeMes() {
        var servicio = servicio(1);
        assertThat(servicio.enviar(ANA, null, "uno").esOk()).isTrue();
        assertThat(servicio.enviar(ANA, null, "dos").esOk()).isFalse();

        reloj.avanzar(Duration.ofDays(31));
        assertThat(servicio.enviar(ANA, null, "tres").esOk()).isTrue();
    }

    @Test
    void alProveedorNoLeLlegaElDniElCelularNiElCorreo() {
        servicio(10).enviar(ANA, null, "Transfiere 50 al 987654321, mi DNI es 45678912 y mi correo es ana@correo.com");

        var texto = enviadoAlProveedor.get(0).get(0).texto();
        assertThat(texto).doesNotContain("987654321", "45678912", "ana@correo.com").contains("50").contains("[número]").contains("[correo]");
        assertThat(repositorio.mensajes.values().iterator().next().get(0).texto()).as("lo guardado no se altera")
                .contains("987654321");
    }

    @Test
    void lasMetricasContabilizanSinContenido() {
        var servicio = servicio(10);
        servicio.enviar(ANA, null, "Mi saldo secreto");

        assertThat(metricas.mensajes).isEqualTo(1);
        assertThat(metricas.llamadas).containsExactly("ok");
        assertThat(metricas.llamadas.toString() + metricas.rechazos).doesNotContain("secreto");
    }

    @Test
    void elLimiteDiarioTambienSeContabiliza() {
        var servicio = new ConversarService(u -> Result.ok(true), repositorio, modelo, new DatosDePrueba(),
                new BorradoresEnMemoria(), metricas, reloj, 1, 20000, Duration.ofSeconds(2), 90);
        servicio.enviar(ANA, null, "uno");
        servicio.enviar(ANA, null, "dos");
        assertThat(metricas.rechazos).containsExactly("limite_diario");
        assertThat(metricas.mensajes).isEqualTo(1);
    }
}
