package com.projects.kapikua_api.shared.evento;

import java.time.OffsetDateTime;

/**
 * La conciliación diaria (CU-19) encontró una diferencia entre Kapikua y la red de recaudación o el banco. Cumplimiento
 * la registra como alerta para el Administrador. La referencia identifica la operación y el día.
 */
public record DiferenciaConciliacion(Long billeteraId, String referencia, String detalle, OffsetDateTime fecha) {}
