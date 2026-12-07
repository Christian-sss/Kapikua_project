package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.out.ApartadoRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.RetencionActivaRepositoryPort;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.Celular;
import com.projects.kapikua_api.billetera.domain.model.RetencionActiva;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** CU-06: el porcentaje se aparta en la transacción del cobro, sin esperar a créditos. */
class RetencionServiceTest {
    static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-06T10:00:00-05:00");
    static final UsuarioId NEGOCIO = new UsuarioId(20L);

    private final BilleteraRepositoryPort billeteras = mock(BilleteraRepositoryPort.class);
    private final RetencionActivaRepositoryPort retenciones = mock(RetencionActivaRepositoryPort.class);
    private final ApartadoRepositoryPort apartados = mock(ApartadoRepositoryPort.class);
    private final RetencionService servicio = new RetencionService(billeteras, retenciones, apartados,
            Clock.fixed(AHORA.toInstant(), ZoneId.of("America/Lima")));

    private Billetera billetera(String saldo, String estado) {
        var b = Billetera.reconstituir(2L, NEGOCIO, new Celular("987654321"), "Bodega", Dinero.de(saldo), Dinero.CERO,
                estado, estado.equals("ACTIVA") ? null : "motivo", AHORA.minusDays(30), 0L);
        when(billeteras.porId(2L)).thenReturn(Optional.of(b));
        when(billeteras.porUsuario(NEGOCIO)).thenReturn(Optional.of(b));
        when(billeteras.guardar(any())).thenAnswer(i -> i.getArgument(0));
        return b;
    }

    @Test
    void conRetencionActivaApartaElPorcentajeYLoRegistraConLaReferenciaDelCobro() {
        var b = billetera("500", "ACTIVA");
        when(retenciones.deBilletera(2L)).thenReturn(Optional.of(new RetencionActiva(2L, 5, 9L)));

        assertThat(servicio.apartarDelCobro(2L, 31L, Dinero.de("333.33"))).isEqualTo(Dinero.de("16.67"));

        assertThat(b.getSaldoApartado()).isEqualTo(Dinero.de("16.67"));
        verify(billeteras).guardar(b);
        verify(apartados).registrar(eq("RET-31"), eq(2L), eq(ApartadoRepositoryPort.Tipo.RETENCION),
                eq(Dinero.de("16.67")), any());
    }

    @Test
    void sinRetencionActivaNoApartaNada() {
        billetera("500", "ACTIVA");
        when(retenciones.deBilletera(2L)).thenReturn(Optional.empty());

        assertThat(servicio.apartarDelCobro(2L, 31L, Dinero.de("200"))).isEqualTo(Dinero.CERO);
        verify(billeteras, never()).guardar(any());
    }

    @Test
    void conLaBilleteraRetenidaNoAparta() {
        billetera("500", "RETENIDA");
        when(retenciones.deBilletera(2L)).thenReturn(Optional.of(new RetencionActiva(2L, 10, 9L)));

        assertThat(servicio.apartarDelCobro(2L, 31L, Dinero.de("200"))).isEqualTo(Dinero.CERO);
        verify(apartados, never()).registrar(any(), any(), any(), any(), any());
    }

    @Test
    void configurarYDesactivarSonPorBilletera() {
        billetera("0", "ACTIVA");
        assertThat(servicio.configurar(NEGOCIO, 10, 9L).esOk()).isTrue();
        verify(retenciones).configurar(eq(new RetencionActiva(2L, 10, 9L)), any());
        assertThat(servicio.desactivar(NEGOCIO, 9L).esOk()).isTrue();
        verify(retenciones).desactivar(2L, 9L);

        when(billeteras.porUsuario(new UsuarioId(99L))).thenReturn(Optional.empty());
        assertThat(servicio.configurar(new UsuarioId(99L), 10, 9L)).isInstanceOf(Result.Err.class);
        assertThat(((Result.Err<Void, ErrorBilletera>) servicio.desactivar(new UsuarioId(99L), 9L)).error())
                .isInstanceOf(ErrorBilletera.BilleteraNoEncontrada.class);
    }
}
