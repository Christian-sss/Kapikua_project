package com.projects.kapikua_api.credito.dto;

import java.util.List;

/**
 * Lo que ve el cliente en la pantalla de crédito: su préstamo, su oferta, invitaciones, garantías y, si su aval pagó
 * cuotas, lo que le debe ({@code deudaConAval}, nulo si no le debe nada). Saga del desembolso (CU-10):
 * {@code desembolsoPendiente} si aceptó y billetera aún no abona; {@code desembolsoAnulado} si su último préstamo se
 * anuló porque billetera rechazó el abono y todavía no solicitó otro.
 */
public record PanelCredito(
        DetallePrestamo prestamo,
        DetalleOferta oferta,
        List<InvitacionPendiente> invitaciones,
        List<Garantia> garantias,
        DeudaConAval deudaConAval,
        boolean desembolsoPendiente,
        boolean desembolsoAnulado
) {
}
