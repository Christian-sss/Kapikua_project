package com.projects.kapikua_api.asistente.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Lo que el modelo entendió: una acción de la lista y, como mucho, un monto y un número de cuotas. Nunca un usuario,
 * un celular ni una cuenta: de quién son los datos lo decide el JWT. Los parámetros fuera de rango se descartan (la
 * pantalla vuelve a validar todo); {@code texto} es la frase del modelo, sin cifras de la cuenta.
 */
public record Interpretacion(Accion accion, BigDecimal monto, Integer cuotas, String texto) {
    public static final BigDecimal MONTO_MAXIMO = new BigDecimal("99999.99");
    public static final int CUOTAS_MAXIMAS = 52;

    public Interpretacion {
        accion = accion == null ? Accion.CONVERSAR : accion;
        monto = montoValido(monto) ? monto.setScale(2, RoundingMode.UNNECESSARY) : null;
        cuotas = cuotas != null && cuotas >= 1 && cuotas <= CUOTAS_MAXIMAS ? cuotas : null;
        texto = texto == null || texto.isBlank() ? null : texto.strip();
    }

    public static Interpretacion de(Accion accion) {
        return new Interpretacion(accion, null, null, null);
    }

    /** La frase del modelo o, si no dio ninguna, la de la acción. */
    public String respuesta() {
        return texto != null ? texto : accion.respuestaPorDefecto();
    }

    private static boolean montoValido(BigDecimal monto) {
        return monto != null && monto.signum() > 0 && monto.compareTo(MONTO_MAXIMO) <= 0
                && monto.stripTrailingZeros().scale() <= 2;
    }
}
