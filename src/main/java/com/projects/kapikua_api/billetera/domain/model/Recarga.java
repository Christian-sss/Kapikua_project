package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;

import java.time.OffsetDateTime;
import java.util.Objects;

/**
 * Recarga con código de pago en efectivo (CU-17). Nace PENDIENTE con el código que entrega la red de recaudación y
 * se cierra cuando llega el depósito: CONFIRMADA si se acredita, o VENCIDA y por devolver si superaría el saldo
 * máximo (RN-34). Un depósito solo se recibe una vez: después la recarga guarda la referencia del proveedor.
 */
public final class Recarga {
    public static final int MAXIMO_REFERENCIA = 40;

    private final Long id;
    private final Long billeteraId;
    private final Dinero monto;
    private final String referencia;
    private final String codigoPago;
    private String referenciaProveedor;
    private EstadoRecarga estado;
    private final OffsetDateTime venceEn;
    private boolean porDevolver;
    private Long transaccionId;
    private final OffsetDateTime fecha;
    private OffsetDateTime fechaCierre;

    private Recarga(Long id, Long billeteraId, Dinero monto, String referencia, String codigoPago,
                    String referenciaProveedor, EstadoRecarga estado, OffsetDateTime venceEn, boolean porDevolver,
                    Long transaccionId, OffsetDateTime fecha, OffsetDateTime fechaCierre) {
        if (monto.esCero()) throw new IllegalArgumentException("Una recarga no puede ser de monto cero");
        if (!referenciaValida(referencia)) throw new IllegalArgumentException("Referencia inválida");
        this.id = id;
        this.billeteraId = Objects.requireNonNull(billeteraId);
        this.monto = monto;
        this.referencia = referencia;
        this.codigoPago = Objects.requireNonNull(codigoPago);
        this.referenciaProveedor = referenciaProveedor;
        this.estado = Objects.requireNonNull(estado);
        this.venceEn = Objects.requireNonNull(venceEn);
        this.porDevolver = porDevolver;
        this.transaccionId = transaccionId;
        this.fecha = Objects.requireNonNull(fecha);
        this.fechaCierre = fechaCierre;
    }

    public static boolean referenciaValida(String referencia) {
        return referencia != null && !referencia.isBlank() && referencia.length() <= MAXIMO_REFERENCIA;
    }

    public static Recarga solicitar(Long billeteraId, Dinero monto, String referencia, String codigoPago,
                                    OffsetDateTime venceEn, OffsetDateTime ahora) {
        return new Recarga(null, billeteraId, monto, referencia, codigoPago, null, EstadoRecarga.PENDIENTE, venceEn,
                false, null, ahora, null);
    }

    public static Recarga reconstituir(Long id, Long billeteraId, Dinero monto, String referencia, String codigoPago,
                                       String referenciaProveedor, String estado, OffsetDateTime venceEn,
                                       boolean porDevolver, Long transaccionId, OffsetDateTime fecha,
                                       OffsetDateTime fechaCierre) {
        return new Recarga(id, billeteraId, monto, referencia, codigoPago, referenciaProveedor,
                EstadoRecarga.desdeNombre(estado), venceEn, porDevolver, transaccionId, fecha, fechaCierre);
    }

    /** Antes de acreditar: la recarga no debe haber recibido otro depósito ni estar confirmada. */
    public Result<Void, ErrorBilletera> admiteDeposito() {
        if (referenciaProveedor != null) return Result.err(new ErrorBilletera.RecargaCerrada(estado.nombre()));
        return estado.admiteDeposito();
    }

    /** El depósito se acreditó con la transacción RECARGA. */
    public Result<Void, ErrorBilletera> confirmar(Long transaccionId, String referenciaProveedor, OffsetDateTime ahora) {
        return admiteDeposito().map(ok -> {
            this.transaccionId = Objects.requireNonNull(transaccionId);
            this.referenciaProveedor = Objects.requireNonNull(referenciaProveedor);
            this.estado = EstadoRecarga.CONFIRMADA;
            this.fechaCierre = ahora;
            return null;
        });
    }

    /** RN-34: el depósito llegó pero no se puede acreditar; queda registrado para devolverlo. */
    public Result<Void, ErrorBilletera> registrarParaDevolucion(String referenciaProveedor, OffsetDateTime ahora) {
        return admiteDeposito().map(ok -> {
            this.referenciaProveedor = Objects.requireNonNull(referenciaProveedor);
            this.estado = EstadoRecarga.VENCIDA;
            this.porDevolver = true;
            if (fechaCierre == null) fechaCierre = ahora;
            return null;
        });
    }

    /** No llegó el depósito antes del vencimiento (CU-17, 8c). */
    public Result<Void, ErrorBilletera> vencer(OffsetDateTime ahora) {
        if (!estaVencidaEn(ahora)) return Result.err(new ErrorBilletera.RecargaCerrada(estado.nombre()));
        return estado.vencer().map(nuevo -> {
            estado = nuevo;
            fechaCierre = ahora;
            return null;
        });
    }

    public boolean estaVencidaEn(OffsetDateTime ahora) {
        return !ahora.isBefore(venceEn);
    }

    public boolean estaPendiente() {
        return estado == EstadoRecarga.PENDIENTE;
    }

    public Long getId() { return id; }

    public Long getBilleteraId() { return billeteraId; }

    public Dinero getMonto() { return monto; }

    public String getReferencia() { return referencia; }

    public String getCodigoPago() { return codigoPago; }

    public String getReferenciaProveedor() { return referenciaProveedor; }

    public String getEstado() { return estado.nombre(); }

    public OffsetDateTime getVenceEn() { return venceEn; }

    public boolean isPorDevolver() { return porDevolver; }

    public Long getTransaccionId() { return transaccionId; }

    public OffsetDateTime getFecha() { return fecha; }

    public OffsetDateTime getFechaCierre() { return fechaCierre; }
}
