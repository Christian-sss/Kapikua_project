package com.projects.kapikua_api.cumplimiento.domain.model;

import com.projects.kapikua_api.shared.Dinero;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Los textos que ve el usuario en las pantallas de alertas y reclamos, y los estados que existen. */
class NombresDeDominioTest {
    @Test
    void cadaReglaDeAlertaTieneSuNombreParaLaPantalla() {
        assertThat(ReglaAlerta.FRACCIONAMIENTO.nombre()).isEqualTo("Fraccionamiento");
        assertThat(ReglaAlerta.CERCA_DEL_TOPE.nombre()).isEqualTo("Cerca del tope");
        assertThat(ReglaAlerta.TRANSFERENCIAS_SEGUIDAS.nombre()).isEqualTo("Transferencias seguidas");
        assertThat(ReglaAlerta.RECARGA_RETIRO_RAPIDO.nombre()).isEqualTo("Recarga y retiro rápidos");
        assertThat(ReglaAlerta.CONCILIACION.nombre()).isEqualTo("Diferencia de conciliación");
        assertThat(ReglaAlerta.values()).hasSize(5);
    }

    @Test
    void cadaMotivoDeReclamoTieneSuDescripcion() {
        assertThat(MotivoReclamo.OPERACION.descripcion()).isEqualTo("Una operación de mi billetera");
        assertThat(MotivoReclamo.CREDITO.descripcion()).isEqualTo("Mi crédito");
        assertThat(MotivoReclamo.COBRO.descripcion()).isEqualTo("Un cobro de cuota");
        assertThat(MotivoReclamo.OTRO.descripcion()).isEqualTo("Otro motivo");
        assertThat(MotivoReclamo.values()).hasSize(4);
    }

    @Test
    void losEstadosDeAlertaYReclamoSonLosDelModelo() {
        assertThat(EstadoAlerta.values()).containsExactly(EstadoAlerta.PENDIENTE, EstadoAlerta.DESCARTADA, EstadoAlerta.ESCALADA);
        assertThat(EstadoReclamo.values()).containsExactly(EstadoReclamo.REGISTRADO, EstadoReclamo.ATENDIDO);
    }

    @Test
    void unEnvioEsUnaTransferenciaOUnPagoANegocio() {
        var ahora = java.time.OffsetDateTime.now();
        assertThat(new OperacionObservada(1L, "TRANSFERENCIA", Dinero.de("10"), ahora).esEnvio()).isTrue();
        assertThat(new OperacionObservada(2L, "PAGO_NEGOCIO", Dinero.de("10"), ahora).esEnvio()).isTrue();
        assertThat(new OperacionObservada(3L, "RECARGA", Dinero.de("10"), ahora).esEnvio()).isFalse();
        assertThat(new OperacionObservada(4L, "RETIRO", Dinero.de("10"), ahora).esEnvio()).isFalse();
    }
}
