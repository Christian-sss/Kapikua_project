package com.projects.kapikua_api.credito.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Objects;

/** Periodo en que la oferta puede aceptarse: desde su emisión hasta el fin del día vigenteHasta. */
public record Vigencia(OffsetDateTime emitidaEn, LocalDate hasta) {

    public Vigencia {
        Objects.requireNonNull(emitidaEn);
        Objects.requireNonNull(hasta);
    }

    public static Vigencia desde(OffsetDateTime ahora, ZoneId zona, int dias) {
        var hoy = ahora.atZoneSameInstant(zona).toLocalDate();
        return new Vigencia(ahora, hoy.plusDays(dias));
    }

    public OffsetDateTime fin(ZoneId zona) {
        return hasta.plusDays(1).atStartOfDay(zona).toOffsetDateTime();
    }

    /** El fin es exclusivo: a las 00:00 del día siguiente a {@code hasta} ya no está vigente. */
    public boolean vigenteEn(OffsetDateTime ahora, ZoneId zona) {
        return ahora.isBefore(fin(zona));
    }
}
