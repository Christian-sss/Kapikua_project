package com.projects.kapikua_api.credito.dto;

import com.projects.kapikua_api.credito.model.CondicionesCredito;
import com.projects.kapikua_api.shared.Dinero;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * La oferta del cliente con lo que puede hacer con ella. {@code monto}, {@code cuotas}, {@code tea} y {@code cuota}
 * son los de la oferta elegida (o confirmada por la EFA). En los niveles 0 a 2 hay además una oferta mejorada con aval
 * ({@code montoConAval} y {@code cuotaConAval}, nulos si no la hay); {@code conAval} es la elección del cliente
 * ({@code null} si aún no elige).
 */
public record DetalleOferta(Long id, String estado, String recomendacion, String motivo,
                            Dinero monto, int cuotas, BigDecimal tea, Dinero cuota, boolean condicionesConfirmadas,
                            Dinero montoSinAval, Dinero cuotaSinAval, Dinero montoConAval, Dinero cuotaConAval,
                            Boolean conAval, List<AvalVista> avales, LocalDate vigenteHasta,
                            String motivoDenegacion, boolean puedeElegir, boolean puedeEnviarAEntidad,
                            boolean puedeAceptar, CondicionesCredito condicionesEfa) {
    public boolean ofreceAval() {
        return montoConAval != null;
    }

    public boolean eligioConAval() {
        return Boolean.TRUE.equals(conAval);
    }
}
