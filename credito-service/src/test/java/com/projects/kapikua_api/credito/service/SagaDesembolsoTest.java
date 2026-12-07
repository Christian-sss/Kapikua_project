package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.EntidadFinanciera;
import com.projects.kapikua_api.credito.client.OperacionesBilletera;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.model.Aval;
import com.projects.kapikua_api.credito.model.CondicionesCredito;
import com.projects.kapikua_api.credito.model.ConstanciaAceptacion;
import com.projects.kapikua_api.credito.model.Oferta;
import com.projects.kapikua_api.credito.model.Prestamo;
import com.projects.kapikua_api.credito.repository.OfertaRepository;
import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.ErrorDominio;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.evento.EventosCredito;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import com.projects.kapikua_api.shared.puerto.Notificador;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static com.projects.kapikua_api.credito.service.PublicadorCreditoTest.AHORA;
import static com.projects.kapikua_api.credito.service.PublicadorCreditoTest.ANA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Saga del desembolso (CU-10, fase 7) con billetera-service caído: el préstamo queda PENDIENTE_DESEMBOLSO, la tarea de
 * cada minuto reintenta con la misma referencia {@code DES-{codigoCredito}} y, cuando billetera vuelve, el préstamo pasa
 * a VIGENTE una sola vez. Si billetera rechaza el abono, se compensa: ANULADO, aval liberado y aviso a la Financiera.
 */
class SagaDesembolsoTest {
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final String REFERENCIA = "DES-EFA-C-1";
    private static final CondicionesCredito CONDICIONES = new CondicionesCredito(Dinero.de("800"), 8,
            new BigDecimal("95"), new BigDecimal("95"), Dinero.de("120"));

    private final PrestamoRepository prestamos = mock(PrestamoRepository.class);
    private final OfertaRepository ofertas = mock(OfertaRepository.class);
    private final OperacionesBilletera billetera = mock(OperacionesBilletera.class);
    private final EntidadFinanciera entidad = mock(EntidadFinanciera.class);
    private final Notificador notificador = mock(Notificador.class);
    private final Oferta oferta = mock(Oferta.class);
    private final List<Object> publicados = new ArrayList<>();
    /** La fila del préstamo: lo que la base devuelve en cada lectura y lo que queda en cada guardado. */
    private final AtomicReference<Prestamo> fila = new AtomicReference<>();

    private final SagaDesembolso saga = new SagaDesembolso(prestamos, ofertas, billetera, entidad,
            new PublicadorCredito(publicados::add), notificador, new EnLaMismaHebra(), Clock.fixed(AHORA.toInstant(), LIMA));

    @BeforeEach
    void prestamoPendiente() {
        fila.set(Prestamo.reconstituir(1L, 7L, ANA, "AYNI_SUR", "EFA-C-1", Dinero.de("800"), new BigDecimal("95"),
                new BigDecimal("95"), 10, new ConstanciaAceptacion(AHORA, "x", "HR-1.0"), true, AHORA, null,
                "PENDIENTE_DESEMBOLSO", null, 0L, List.of(), false));
        when(prestamos.porId(1L)).thenAnswer(i -> Optional.of(fila.get()));
        when(prestamos.guardar(any())).thenAnswer(i -> {
            fila.set(i.getArgument(0));
            return fila.get();
        });
        when(prestamos.idsPendientesDeDesembolso())
                .thenAnswer(i -> fila.get().estaPendienteDeDesembolso() ? List.of(1L) : List.of());
        when(ofertas.porId(7L)).thenReturn(Optional.of(oferta));
        when(oferta.getId()).thenReturn(7L);
        when(oferta.getCondiciones()).thenReturn(CONDICIONES);
        when(billetera.configurarRetencion(ANA, 10, 1L)).thenReturn(Result.ok());
        when(entidad.anularDesembolso(anyString(), anyString())).thenReturn(Result.ok());
    }

    @Test
    void conBilleteraCaidaElPrestamoQuedaPendienteYElReintentoLoDesembolsaUnaSolaVez() {
        when(billetera.acreditarDesembolso(eq(ANA), eq(Dinero.de("800")), eq(REFERENCIA), anyString()))
                .thenReturn(Result.err(new ErrorCredito.BilleteraNoDisponible()))
                .thenReturn(Result.err(new ErrorCredito.BilleteraNoDisponible()))
                .thenReturn(Result.ok(77L));

        assertThat(saga.avanzar(1L).estado()).isEqualTo(SagaDesembolso.Estado.PENDIENTE);
        assertThat(fila.get().getEstado()).isEqualTo("PENDIENTE_DESEMBOLSO");
        assertThat(fila.get().getCuotas()).isEmpty();
        assertThat(fila.get().getFechaDesembolso()).isNull();
        assertThat(publicados).isEmpty();

        assertThat(saga.reintentarPendientes()).isZero();     // billetera sigue caída
        assertThat(saga.reintentarPendientes()).isEqualTo(1); // billetera volvió
        assertThat(saga.reintentarPendientes()).isZero();     // ya no queda nada pendiente
        assertThat(saga.avanzar(1L).estado()).isEqualTo(SagaDesembolso.Estado.DESEMBOLSADO);

        verify(billetera, times(3)).acreditarDesembolso(eq(ANA), eq(Dinero.de("800")), eq(REFERENCIA), anyString());
        verify(billetera, times(1)).configurarRetencion(ANA, 10, 1L);
        assertThat(fila.get().getEstado()).isEqualTo("VIGENTE");
        assertThat(fila.get().getFechaDesembolso()).isEqualTo(AHORA);
        assertThat(fila.get().getCuotas()).hasSize(8);
        assertThat(fila.get().getCuotas().getFirst().getFechaVencimiento()).isAfter(AHORA.toLocalDate());
        assertThat(publicados).usingRecursiveFieldByFieldElementComparatorIgnoringFields("idEvento", "fecha")
                .containsExactly(new EventosCredito.PrestamoDesembolsado(ANA, "EFA-C-1"));
        verify(entidad, never()).anularDesembolso(anyString(), anyString());
    }

    @Test
    void siBilleteraRechazaElAbonoSeAnulaYSeAvisaALaFinanciera() {
        var aval = mock(Aval.class);
        when(oferta.avalAceptadoOActivo()).thenReturn(Optional.of(aval));
        when(billetera.acreditarDesembolso(eq(ANA), eq(Dinero.de("800")), eq(REFERENCIA), anyString()))
                .thenReturn(Result.err(new ErrorCredito.DesembolsoNoPermitido("La billetera está bloqueada.")));

        var avance = saga.avanzar(1L);

        assertThat(avance.estado()).isEqualTo(SagaDesembolso.Estado.ANULADO);
        assertThat(avance.motivo()).contains("La billetera está bloqueada.");
        assertThat(fila.get().getEstado()).isEqualTo("ANULADO");
        assertThat(fila.get().getCuotas()).isEmpty();
        verify(oferta).liberarAval(AHORA);
        verify(ofertas).guardar(oferta);
        verify(entidad).anularDesembolso(eq("EFA-C-1"), anyString());
        verify(notificador).notificar(ANA, Notificador.Aviso.CREDITO);
        verify(billetera, never()).configurarRetencion(any(), any(Integer.class), any());
        assertThat(publicados).isEmpty();

        assertThat(saga.reintentarPendientes()).isZero();
        verify(billetera, times(1)).acreditarDesembolso(any(), any(), anyString(), anyString());
    }

    @Test
    void siBilleteraNoConfiguraLaRetencionElDesembolsoIgualSeConfirma() {
        when(billetera.acreditarDesembolso(eq(ANA), eq(Dinero.de("800")), eq(REFERENCIA), anyString()))
                .thenReturn(Result.ok(77L));
        when(billetera.configurarRetencion(ANA, 10, 1L)).thenReturn(Result.err(new ErrorCredito.BilleteraNoDisponible()));

        assertThat(saga.avanzar(1L).estado()).isEqualTo(SagaDesembolso.Estado.DESEMBOLSADO);
        assertThat(fila.get().getEstado()).isEqualTo("VIGENTE");
        assertThat(publicados).hasSize(1);
    }

    @Test
    void siOtroIntentoConfirmoPrimeroSoloLeeComoQuedo() {
        when(billetera.acreditarDesembolso(eq(ANA), eq(Dinero.de("800")), eq(REFERENCIA), anyString()))
                .thenReturn(Result.ok(77L));
        var yaDesembolsado = Prestamo.desembolsar(oferta(), "EFA-C-1", 10, fila.get().getConstancia(), AHORA, LIMA);
        doAnswer(i -> {
            // El otro intento (la tarea o el cliente) guardó antes: la versión ya no coincide.
            fila.set(yaDesembolsado);
            throw new OptimisticLockingFailureException("versión");
        }).when(prestamos).guardar(any());

        assertThat(saga.avanzar(1L).estado()).isEqualTo(SagaDesembolso.Estado.DESEMBOLSADO);
        assertThat(publicados).isEmpty();
    }

    private Oferta oferta() {
        var aceptada = mock(Oferta.class);
        when(aceptada.estaAceptada()).thenReturn(true);
        when(aceptada.getId()).thenReturn(7L);
        when(aceptada.getUsuarioId()).thenReturn(ANA);
        when(aceptada.getCondiciones()).thenReturn(CONDICIONES);
        return aceptada;
    }

    /** Las transacciones locales corren en la misma hebra, sin base. */
    private static final class EnLaMismaHebra implements EjecutorTransaccional {
        @Override
        public <T> T ejecutar(Supplier<T> bloque) {
            return bloque.get();
        }

        @Override
        public <T, E extends ErrorDominio> Result<T, E> ejecutarResultado(Supplier<Result<T, E>> bloque) {
            return bloque.get();
        }
    }
}
