package com.projects.kapikua_api.billetera.application.port.in;

import com.projects.kapikua_api.shared.Dinero;

public record ResumenCobros(int semanas, Dinero totalCobrado, int semanasConCobros, int cantidadCobros,
                            int pagadoresDistintos, long diasAntiguedad) {
}
