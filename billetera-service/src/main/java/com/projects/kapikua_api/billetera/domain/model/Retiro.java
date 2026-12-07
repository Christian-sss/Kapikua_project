package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Objects;

/**
 * Retiro a una cuenta bancaria propia (CU-18). Guarda una copia del CCI porque la cuenta puede cambiar después.
 * Todo retiro termina COMPLETADO o REVERTIDO (RNF-19).
 */
public final class Retiro {
    private static final int MAXIMO_MOTIVO = 150;

    private final Long id;
    private final Long billeteraId;
    private final Long cuentaDestinoId;
    private final Cci cci;
    private final Dinero monto;
    private final String referencia;
    private String referenciaBanco;
    private EstadoRetiro estado;
    private String motivo;
    private Long transaccionId;
    private final OffsetDateTime fecha;
    private OffsetDateTime fechaCierre;

    private Retiro(Long id, Long billeteraId, Long cuentaDestinoId, Cci cci, Dinero monto, String referencia,
                   String referenciaBanco, EstadoRetiro estado, String motivo, Long transaccionId,
                   OffsetDateTime fecha, OffsetDateTime fechaCierre) {
        if (monto.esCero()) throw new IllegalArgumentException("Un retiro no puede ser de monto cero");
        if (!Recarga.referenciaValida(referencia)) throw new IllegalArgumentException("Referencia inválida");
        this.id = id;
        this.billeteraId = Objects.requireNonNull(billeteraId);
        this.cuentaDestinoId = Objects.requireNonNull(cuentaDestinoId);
        this.cci = Objects.requireNonNull(cci);
        this.monto = monto;
        this.referencia = referencia;
        this.referenciaBanco = referenciaBanco;
        this.estado = Objects.requireNonNull(estado);
        this.motivo = motivo;
        this.transaccionId = transaccionId;
        this.fecha = Objects.requireNonNull(fecha);
        this.fechaCierre = fechaCierre;
    }

    public static Retiro solicitar(Long billeteraId, CuentaDestino cuenta, Dinero monto, String referencia,
                                   OffsetDateTime ahora) {
        return new Retiro(null, billeteraId, Objects.requireNonNull(cuenta.id()), cuenta.cci(), monto, referencia,
                null, EstadoRetiro.SOLICITADO, null, null, ahora, null);
    }

    public static Retiro reconstituir(Long id, Long billeteraId, Long cuentaDestinoId, Cci cci, Dinero monto,
                                      String referencia, String referenciaBanco, String estado, String motivo,
                                      Long transaccionId, OffsetDateTime fecha, OffsetDateTime fechaCierre) {
        return new Retiro(id, billeteraId, cuentaDestinoId, cci, monto, referencia, referenciaBanco,
                EstadoRetiro.desdeNombre(estado), motivo, transaccionId, fecha, fechaCierre);
    }

    /** El banco recibió la orden (CU-18, paso 8). Si ya respondió, no retrocede. */
    public Result<Void, ErrorBilletera> marcarEnProceso(String referenciaBanco) {
        return estado.admiteRespuesta().map(ok -> {
            if (estado == EstadoRetiro.SOLICITADO) estado = EstadoRetiro.EN_PROCESO;
            if (this.referenciaBanco == null) this.referenciaBanco = referenciaBanco;
            return null;
        });
    }

    /** El banco confirmó (CU-18, paso 10): el monto salió con la transacción RETIRO. */
    public Result<Void, ErrorBilletera> completar(Long transaccionId, String referenciaBanco, OffsetDateTime ahora) {
        return estado.admiteRespuesta().map(ok -> {
            this.transaccionId = Objects.requireNonNull(transaccionId);
            if (referenciaBanco != null) this.referenciaBanco = referenciaBanco;
            estado = EstadoRetiro.COMPLETADO;
            fechaCierre = ahora;
            return null;
        });
    }

    /** RN-37: el banco lo rechazó o no lo confirmó a tiempo; el monto vuelve al saldo disponible. */
    public Result<Void, ErrorBilletera> revertir(String motivo, OffsetDateTime ahora) {
        return estado.admiteRespuesta().map(ok -> {
            var texto = motivo == null || motivo.isBlank() ? "Retiro no confirmado por el banco" : motivo.strip();
            this.motivo = texto.substring(0, Math.min(MAXIMO_MOTIVO, texto.length()));
            estado = EstadoRetiro.REVERTIDO;
            fechaCierre = ahora;
            return null;
        });
    }

    /** RN-37: más de las horas permitidas sin respuesta final del banco. */
    public boolean sinConfirmarDespuesDe(Duration plazo, OffsetDateTime ahora) {
        return estaAbierto() && !ahora.isBefore(fecha.plus(plazo));
    }

    public boolean estaAbierto() {
        return estado instanceof EstadoRetiro.Abierto;
    }

    public Long getId() { return id; }

    public Long getBilleteraId() { return billeteraId; }

    public Long getCuentaDestinoId() { return cuentaDestinoId; }

    public Cci getCci() { return cci; }

    public Dinero getMonto() { return monto; }

    public String getReferencia() { return referencia; }

    public String getReferenciaBanco() { return referenciaBanco; }

    public String getEstado() { return estado.nombre(); }

    public String getMotivo() { return motivo; }

    public Long getTransaccionId() { return transaccionId; }

    public OffsetDateTime getFecha() { return fecha; }

    public OffsetDateTime getFechaCierre() { return fechaCierre; }
}
