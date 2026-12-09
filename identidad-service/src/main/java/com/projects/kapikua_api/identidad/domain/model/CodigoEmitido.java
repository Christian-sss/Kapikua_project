package com.projects.kapikua_api.identidad.domain.model;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.CodigoError;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.random.RandomGenerator;

/**
 * Un código de un solo uso (OTP) ya emitido: seis dígitos atados al detalle de una operación, que vence y se anula al
 * usarse, al vencer o tras {@value #INTENTOS_MAXIMOS} intentos fallidos. La comparación es en tiempo constante.
 */
public final class CodigoEmitido {
    public static final int INTENTOS_MAXIMOS = 3;

    private final String codigo;
    private final String detalle;
    private final Instant vence;
    private int intentosFallidos;
    private boolean anulado;

    private CodigoEmitido(String codigo, String detalle, Instant vence) {
        this.codigo = codigo;
        this.detalle = detalle;
        this.vence = vence;
    }

    public static CodigoEmitido nuevo(RandomGenerator aleatorio, String detalleOperacion, Instant vence) {
        return new CodigoEmitido(String.format("%06d", aleatorio.nextInt(1_000_000)), detalleOperacion, vence);
    }

    public String codigo() {
        return codigo;
    }

    public int intentosFallidos() {
        return intentosFallidos;
    }

    /** Después de verificar: si ya no sirve (se usó, venció o agotó los intentos) hay que descartarlo. */
    public boolean anulado() {
        return anulado;
    }

    public Result<Void, CodigoError> verificar(String recibido, String detalleOperacion, Instant ahora) {
        if (anulado || !ahora.isBefore(vence)) {
            anulado = true;
            return Result.err(new CodigoError.Vencido());
        }
        if (iguales(codigo, recibido) && detalle.equals(detalleOperacion)) {
            anulado = true;
            return Result.ok();
        }
        intentosFallidos++;
        if (intentosFallidos >= INTENTOS_MAXIMOS) anulado = true;
        return Result.err(new CodigoError.Invalido());
    }

    private static boolean iguales(String esperado, String recibido) {
        if (recibido == null) return false;
        return MessageDigest.isEqual(esperado.getBytes(StandardCharsets.UTF_8),
                recibido.trim().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String toString() {
        return "CodigoEmitido[codigo=******, intentosFallidos=" + intentosFallidos + ", anulado=" + anulado + "]";
    }
}
