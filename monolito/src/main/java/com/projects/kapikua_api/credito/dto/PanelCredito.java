package com.projects.kapikua_api.credito.dto;

import java.util.List;

/**
 * Lo que ve el cliente en la pantalla de crédito: su préstamo, su oferta, invitaciones, garantías y, si su aval pagó
 * cuotas, lo que le debe ({@code deudaConAval}, nulo si no le debe nada).
 */
public record PanelCredito(DetallePrestamo prestamo, DetalleOferta oferta, List<InvitacionPendiente> invitaciones,
                           List<Garantia> garantias, DeudaConAval deudaConAval) {
}
