package com.projects.kapikua_api.asistente.domain.service;

import java.util.regex.Pattern;

/**
 * Minimización de datos antes de enviar texto al proveedor del modelo (ADR-22, Ley 29733): nunca el DNI, el celular
 * completo, cuentas ni correos. Los montos (como mucho 5 dígitos enteros) y el número de cuotas no se tocan.
 */
public final class Minimizador {
    static final String NUMERO = "[número]";
    static final String CORREO = "[correo]";
    private static final Pattern CORREO_ELECTRONICO = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    private static final Pattern CELULAR_CON_SEPARADORES = Pattern.compile("(?<!\\d)9\\d{2}[ -]\\d{3}[ -]\\d{3}(?!\\d)");
    private static final Pattern DIGITOS_LARGOS = Pattern.compile("\\d{7,}");

    private Minimizador() {}

    public static String enmascarar(String texto) {
        if (texto == null) return null;
        var sinCorreos = CORREO_ELECTRONICO.matcher(texto).replaceAll(CORREO);
        var sinCelulares = CELULAR_CON_SEPARADORES.matcher(sinCorreos).replaceAll(NUMERO);
        return DIGITOS_LARGOS.matcher(sinCelulares).replaceAll(NUMERO);
    }
}
