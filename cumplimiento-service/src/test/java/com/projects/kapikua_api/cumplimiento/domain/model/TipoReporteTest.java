package com.projects.kapikua_api.cumplimiento.domain.model;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** El catálogo de reportes del Administrador: su ruta, su filtro y los estados que acepta. */
class TipoReporteTest {
    @Test
    void laRutaEsElNombreDelTipoEnMinusculas() {
        assertThat(Arrays.stream(TipoReporte.values()).map(TipoReporte::ruta))
                .containsExactly("clientes", "transacciones", "creditos", "cobranza", "conciliacion");
    }

    @Test
    void cadaTipoTieneNombreFiltroYEstados() {
        assertThat(TipoReporte.CLIENTES.nombre()).isEqualTo("Clientes");
        assertThat(TipoReporte.CLIENTES.filtro()).isEqualTo("Estado de la billetera");
        assertThat(TipoReporte.CLIENTES.estados()).containsExactly("ACTIVA", "RETENIDA", "BLOQUEADA");
        assertThat(TipoReporte.TRANSACCIONES.filtro()).isEqualTo("Tipo");
        assertThat(TipoReporte.TRANSACCIONES.estados()).hasSize(7).contains("RECARGA", "RETIRO", "PAGO_CUOTA");
        assertThat(TipoReporte.CREDITOS.estados()).containsExactly("VIGENTE", "EN_MORA", "PAGADO");
        assertThat(TipoReporte.COBRANZA.estados()).containsExactly("PENDIENTE", "PAGADA", "VENCIDA");
        assertThat(TipoReporte.CONCILIACION.nombre()).isEqualTo("Conciliación");
        assertThat(TipoReporte.CONCILIACION.estados()).containsExactly("CONCILIADA", "CON_DIFERENCIA", "PENDIENTE");
    }

    @Test
    void soloSeAceptaUnEstadoDeSuLista() {
        for (var tipo : TipoReporte.values()) {
            assertThat(tipo.estadoValido(null)).as("%s sin filtro", tipo).isNull();
            assertThat(tipo.estadoValido("NO_EXISTE")).as("%s con un estado ajeno", tipo).isNull();
            assertThat(tipo.estadoValido("activa")).as("%s distingue mayúsculas", tipo).isNull();
            for (var estado : tipo.estados()) assertThat(tipo.estadoValido(estado)).isEqualTo(estado);
        }
        assertThat(TipoReporte.CREDITOS.estadoValido("ACTIVA")).as("un estado de otro tipo").isNull();
    }
}
