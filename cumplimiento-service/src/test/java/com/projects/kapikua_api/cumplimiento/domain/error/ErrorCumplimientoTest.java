package com.projects.kapikua_api.cumplimiento.domain.error;

import com.projects.kapikua_api.shared.ErrorDominio;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los códigos (CM-xx) y los mensajes que el usuario lee en pantalla. Son parte del contrato del servicio: un refactor
 * no debe cambiarlos.
 */
class ErrorCumplimientoTest {
    private static Map<ErrorCumplimiento, String[]> todos() {
        var m = new LinkedHashMap<ErrorCumplimiento, String[]>();
        m.put(new ErrorCumplimiento.AlertaNoEncontrada(), new String[]{"CM-10", "La alerta no existe."});
        m.put(new ErrorCumplimiento.AlertaYaRevisada(), new String[]{"CM-11", "La alerta ya fue revisada; su decisión no se puede cambiar."});
        m.put(new ErrorCumplimiento.DecisionInvalida(), new String[]{"CM-12", "Elige si la alerta se descarta o se escala."});
        m.put(new ErrorCumplimiento.ComentarioInvalido(), new String[]{"CM-13", "Escribe un comentario de 5 a 255 caracteres."});
        m.put(new ErrorCumplimiento.MotivoBloqueoInvalido(), new String[]{"CM-14", "Para bloquear la billetera escribe un motivo de 5 a 150 caracteres."});
        m.put(new ErrorCumplimiento.BloqueoSoloAlEscalar(), new String[]{"CM-15", "Solo se puede bloquear la billetera al escalar la alerta."});
        m.put(new ErrorCumplimiento.BloqueoFallido("billetera caída"), new String[]{"CM-16", "No se pudo bloquear la billetera: billetera caída"});
        m.put(new ErrorCumplimiento.ReclamoNoEncontrado(), new String[]{"CM-20", "El reclamo no existe."});
        m.put(new ErrorCumplimiento.MotivoRequerido(), new String[]{"CM-21", "Elige el motivo del reclamo."});
        m.put(new ErrorCumplimiento.DetalleInvalido(482), new String[]{"CM-22", "Describe el problema en 10 a 482 caracteres."});
        m.put(new ErrorCumplimiento.OperacionAjena(), new String[]{"CM-23", "No encontramos esa operación en tu billetera. Revisa el número."});
        m.put(new ErrorCumplimiento.ReclamoYaAtendido(), new String[]{"CM-24", "El reclamo ya fue atendido."});
        m.put(new ErrorCumplimiento.RespuestaInvalida(), new String[]{"CM-25", "Escribe una respuesta de 10 a 500 caracteres."});
        m.put(new ErrorCumplimiento.ProrrogaYaRegistrada(), new String[]{"CM-26", "Este reclamo ya tuvo una prórroga."});
        m.put(new ErrorCumplimiento.JustificacionInvalida(), new String[]{"CM-27", "Justifica la prórroga en 10 a 255 caracteres."});
        m.put(new ErrorCumplimiento.OperacionConcurrente(), new String[]{"CM-28", "Otra persona lo revisó al mismo tiempo. Vuelve a abrirlo."});
        return m;
    }

    @Test
    void cadaErrorTieneSuCodigoYSuMensajeDePantalla() {
        todos().forEach((error, esperado) -> {
            assertThat(error.codigo()).as("código de %s", error).isEqualTo(esperado[0]);
            assertThat(error.mensaje()).as("mensaje de %s", error).isEqualTo(esperado[1]);
        });
    }

    @Test
    void losCodigosNoSeRepitenYTodosSonErroresDeDominio() {
        var errores = todos().keySet();
        assertThat(errores).hasSize(16).allSatisfy(e -> assertThat(e).isInstanceOf(ErrorDominio.class));
        assertThat(errores.stream().map(ErrorCumplimiento::codigo)).doesNotHaveDuplicates()
                .allSatisfy(c -> assertThat(c).matches("CM-\\d{2}"));
    }

    @Test
    void losErroresConDatosLosConservanYSeComparanPorValor() {
        assertThat(new ErrorCumplimiento.DetalleInvalido(300)).isEqualTo(new ErrorCumplimiento.DetalleInvalido(300))
                .isNotEqualTo(new ErrorCumplimiento.DetalleInvalido(301));
        assertThat(new ErrorCumplimiento.BloqueoFallido("x").detalle()).isEqualTo("x");
        assertThat(new ErrorCumplimiento.DetalleInvalido(300).maximo()).isEqualTo(300);
    }
}
