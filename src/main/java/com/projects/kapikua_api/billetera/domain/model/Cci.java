package com.projects.kapikua_api.billetera.domain.model;

import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.shared.Result;

/** Código de cuenta interbancario: 20 dígitos; los 3 primeros identifican al banco. */
public record Cci(String numero) {
    public Cci {
        if (numero == null || !numero.matches("\\d{20}")) throw new IllegalArgumentException("CCI inválido");
    }

    public static Result<Cci, ErrorBilletera> de(String texto) {
        var limpio = texto == null ? "" : texto.replaceAll("[\\s-]", "");
        return limpio.matches("\\d{20}") ? Result.ok(new Cci(limpio)) : Result.err(new ErrorBilletera.CciInvalido());
    }

    public String codigoBanco() {
        return numero.substring(0, 3);
    }

    public String enmascarado() {
        return "•••• " + numero.substring(16);
    }
}
