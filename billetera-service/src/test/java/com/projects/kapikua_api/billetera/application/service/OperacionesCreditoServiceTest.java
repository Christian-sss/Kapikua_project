package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.out.ApartadoRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.ParametrosTopes;
import com.projects.kapikua_api.billetera.application.port.out.TransaccionRepositoryPort;
import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.Celular;
import com.projects.kapikua_api.billetera.domain.model.TiposTransaccion;
import com.projects.kapikua_api.billetera.domain.model.Transaccion;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Fase 6: las operaciones que pide créditos son idempotentes por la referencia (repetirla no mueve el saldo). */
class OperacionesCreditoServiceTest {
    static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-06T10:00:00-05:00");
    static final UsuarioId ANA = new UsuarioId(10L);

    private final BilleteraRepositoryPort billeteras = mock(BilleteraRepositoryPort.class);
    private final TransaccionRepositoryPort transacciones = mock(TransaccionRepositoryPort.class);
    private final ParametrosTopes topes = mock(ParametrosTopes.class);
    private final PublicadorTransacciones publicador = mock(PublicadorTransacciones.class);
    private final Map<String, Dinero> registrados = new HashMap<>();
    private final ApartadoRepositoryPort apartados = new ApartadoRepositoryPort() {
        @Override
        public Optional<Dinero> porReferencia(String referencia) {
            return Optional.ofNullable(registrados.get(referencia));
        }

        @Override
        public void registrar(String referencia, Long billeteraId, Tipo tipo, Dinero monto, OffsetDateTime fecha) {
            registrados.put(referencia, monto);
        }
    };
    private final OperacionesCreditoService servicio = new OperacionesCreditoService(billeteras, transacciones, topes,
            publicador, apartados, Clock.fixed(AHORA.toInstant(), ZoneId.of("America/Lima")));

    private Billetera ana;

    @BeforeEach
    void preparar() {
        ana = Billetera.reconstituir(1L, ANA, new Celular("987654321"), null, Dinero.de("100"), Dinero.CERO,
                "ACTIVA", null, AHORA.minusDays(30), 0L);
        when(billeteras.porUsuario(ANA)).thenAnswer(i -> Optional.of(ana));
        when(billeteras.guardar(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static <T> T ok(Result<T, ?> r) {
        assertThat(r).isInstanceOf(Result.Ok.class);
        return ((Result.Ok<T, ?>) r).valor();
    }

    @Test
    void apartarDosVecesConLaMismaReferenciaApartaUnaSolaVez() {
        assertThat(ok(servicio.apartar(ANA, Dinero.de("40"), "APA-1"))).isEqualTo(Dinero.de("40"));
        assertThat(ok(servicio.apartar(ANA, Dinero.de("40"), "APA-1"))).isEqualTo(Dinero.de("40"));

        assertThat(ana.getSaldoApartado()).isEqualTo(Dinero.de("40"));
        verify(billeteras, times(1)).guardar(any());
    }

    @Test
    void liberarDosVecesConLaMismaReferenciaLiberaUnaSolaVez() {
        ok(servicio.apartar(ANA, Dinero.de("40"), "APA-1"));
        assertThat(ok(servicio.liberarApartado(ANA, Dinero.de("15"), "LIB-1"))).isEqualTo(Dinero.de("15"));
        assertThat(ok(servicio.liberarApartado(ANA, Dinero.de("15"), "LIB-1"))).isEqualTo(Dinero.de("15"));

        assertThat(ana.getSaldoApartado()).isEqualTo(Dinero.de("25"));
        verify(billeteras, times(2)).guardar(any());
    }

    @Test
    void unCargoConReferenciaYaUsadaDevuelveElPrimeroSinCobrar() {
        var existente = new Transaccion(55L, TiposTransaccion.PAGO_CUOTA, Dinero.de("30"), "CUO-1", null, AHORA,
                List.of(new Transaccion.Movimiento(1L, Dinero.de("30").valor().negate(), Dinero.de("70"))));
        when(transacciones.porReferencia("CUO-1")).thenReturn(Optional.of(existente));

        var cargo = ok(servicio.cobrar(ANA, Dinero.de("30"), Dinero.CERO, true, false, "CUO-1", "Cuota 1"));

        assertThat(cargo.nuevo()).isFalse();
        assertThat(cargo.transaccionId()).isEqualTo(55L);
        assertThat(ana.getSaldo()).isEqualTo(Dinero.de("100"));
        verify(billeteras, never()).guardar(any());
        verifyNoInteractions(publicador, topes);
    }

    @Test
    void unDesembolsoConReferenciaYaUsadaDevuelveLaMismaTransaccion() {
        var existente = new Transaccion(77L, TiposTransaccion.DESEMBOLSO, Dinero.de("800"), "DES-1", null, AHORA,
                List.of(new Transaccion.Movimiento(1L, Dinero.de("800").valor(), Dinero.de("900"))));
        when(transacciones.porReferencia("DES-1")).thenReturn(Optional.of(existente));

        assertThat(ok(servicio.acreditarDesembolso(ANA, Dinero.de("800"), "DES-1", "Desembolso"))).isEqualTo(77L);
        verify(billeteras, never()).guardar(any());
        verifyNoInteractions(publicador, topes);
    }
}
