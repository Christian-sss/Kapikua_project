package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.UsuarioId;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Object Mother: lleva una oferta a cada estado usando solo su comportamiento público,
 * para que las pruebas no dependan de cómo se guarda el estado por dentro.
 */
final class OfertasDePrueba {
    static final ZoneId LIMA = ZoneId.of("America/Lima");
    static final OffsetDateTime AHORA = OffsetDateTime.of(2026, 11, 9, 10, 0, 0, 0, ZoneOffset.ofHours(-5));
    /** Con 7 días de vigencia desde AHORA, la oferta es aceptable hasta el 16-nov inclusive. */
    static final OffsetDateTime FIN_VIGENCIA = OffsetDateTime.of(2026, 11, 17, 0, 0, 0, 0, ZoneOffset.ofHours(-5));
    static final UsuarioId DEUDOR = new UsuarioId(1L);
    static final UsuarioId AVAL = new UsuarioId(2L);
    static final CondicionesCredito CONDICIONES = new CondicionesCredito(Dinero.de("800"), 8,
            new BigDecimal("95"), new BigDecimal("95"), Dinero.de("112.50"));

    private OfertasDePrueba() {
    }

    static Oferta pendiente() {
        return Oferta.crear(10L, DEUDOR, true, AHORA, LIMA, 7);
    }

    static Oferta en(String estado) {
        var oferta = pendiente();
        switch (estado) {
            case "PENDIENTE_EFA" -> { }
            case "CONFIRMADA" -> oferta.confirmar("EFA-S-1", CONDICIONES, AHORA);
            case "DENEGADA" -> oferta.denegar("EFA-S-1", "Sobreendeudamiento", AHORA);
            case "ACEPTADA" -> {
                oferta.confirmar("EFA-S-1", CONDICIONES, AHORA);
                oferta.aceptar(AHORA, LIMA);
            }
            case "VENCIDA" -> oferta.vencer(FIN_VIGENCIA, LIMA);
            default -> throw new IllegalArgumentException("Estado sin receta: " + estado);
        }
        if (!oferta.getEstado().equals(estado)) {
            throw new IllegalStateException("La receta de " + estado + " terminó en " + oferta.getEstado());
        }
        return oferta;
    }
}
