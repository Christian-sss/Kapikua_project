package com.projects.kapikua_api.evaluacion.infrastructure.adapter.in.evento;

import com.projects.kapikua_api.evaluacion.application.port.in.ActualizarHistorialUseCase;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.evento.EventosCredito.AtrasoDetectado;
import com.projects.kapikua_api.shared.evento.EventosCredito.AvalReembolsado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PrestamoDesembolsado;
import com.projects.kapikua_api.shared.evento.EventosCredito.PrestamoPagado;
import com.projects.kapikua_api.shared.evento.UsuarioRegistrado;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Evaluación sube o baja el nivel y aplica el bloqueo interno con lo que publican identidad y créditos. */
class OyenteEventosCreditoTest {
    private static final UsuarioId ANA = new UsuarioId(5L);

    private final ActualizarHistorialUseCase historial = mock(ActualizarHistorialUseCase.class);
    private final ConsumoIdempotente consumo = mock(ConsumoIdempotente.class);
    private final Set<UUID> vistos = new HashSet<>();
    private OyenteEventosCredito oyente;

    @BeforeEach
    void preparar() {
        // Igual que el real: el trabajo corre solo si el id del evento es nuevo.
        when(consumo.procesar(any(UUID.class), any(Runnable.class))).thenAnswer(i -> {
            if (!vistos.add(i.getArgument(0))) return false;
            i.<Runnable>getArgument(1).run();
            return true;
        });
        oyente = new OyenteEventosCredito(historial, consumo);
    }

    @Test
    void alRegistrarseUnUsuarioSeAbreSuHistorial() {
        oyente.alRegistrarseUnUsuario(new UsuarioRegistrado(ANA, "987654321", "Bodega Ana"));
        verify(historial).abrirHistorial(ANA);
    }

    @Test
    void cadaEventoDeCreditoActualizaElHistorial() {
        oyente.alDesembolsar(new PrestamoDesembolsado(ANA, "EFA-C-1"));
        oyente.alAtrasarse(new AtrasoDetectado(ANA, 1L, 12));
        oyente.alPagarse(new PrestamoPagado(ANA, 1L, true));
        oyente.alReembolsarAlAval(new AvalReembolsado(ANA, 1L));

        verify(historial).registrarDesembolso(ANA);
        verify(historial).registrarAtraso(ANA, 12);
        verify(historial).registrarCreditoPagado(ANA, true);
        verify(historial).registrarReembolsoAval(ANA);
    }

    @Test
    void elMismoEventoEntregadoDosVecesSeAplicaUnaSolaVez() {
        var atraso = new AtrasoDetectado(ANA, 1L, 12);
        oyente.alAtrasarse(atraso);
        oyente.alAtrasarse(atraso);
        verify(historial, times(1)).registrarAtraso(ANA, 12);
    }

    @Test
    void siFallaLaActualizacionElErrorSubeParaQueElMensajeSeReintente() {
        doThrow(new IllegalStateException("sin política vigente")).when(historial).registrarAtraso(ANA, 12);
        assertThatThrownBy(() -> oyente.alAtrasarse(new AtrasoDetectado(ANA, 1L, 12)))
                .isInstanceOf(IllegalStateException.class);
    }
}
