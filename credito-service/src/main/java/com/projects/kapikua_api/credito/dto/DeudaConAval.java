package com.projects.kapikua_api.credito.dto;

import com.projects.kapikua_api.shared.Dinero;

/** Lo que el deudor debe a su aval por las cuotas que este pagó (RN-33). */
public record DeudaConAval(String aval, Dinero pagado, Dinero reembolsado, Dinero pendiente) {
}
