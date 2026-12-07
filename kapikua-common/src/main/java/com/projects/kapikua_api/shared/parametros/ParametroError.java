package com.projects.kapikua_api.shared.parametros;

import com.projects.kapikua_api.shared.ErrorDominio;

import java.time.LocalDate;

public sealed interface ParametroError extends ErrorDominio {
    record NoVigente(String codigoParametro, LocalDate fecha) implements ParametroError {
        public String codigo()  { return "CM-01"; }
        public String mensaje() { return "No hay un valor vigente del parámetro " + codigoParametro + " al " + fecha + "."; }
    }

    /** Cumplimiento no respondió a tiempo: sin sus parámetros no se puede operar. */
    record ServicioNoDisponible(String detalle) implements ParametroError {
        public String codigo()  { return "CM-02"; }
        public String mensaje() { return "No se pudieron consultar los parámetros vigentes: " + detalle; }
    }
}
