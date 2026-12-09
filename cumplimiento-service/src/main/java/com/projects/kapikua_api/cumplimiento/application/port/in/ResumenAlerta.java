package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.cumplimiento.domain.model.EstadoAlerta;
import com.projects.kapikua_api.cumplimiento.domain.model.ReglaAlerta;

import java.time.OffsetDateTime;

public record ResumenAlerta(Long id, ReglaAlerta regla, Cliente cliente, String detalle, OffsetDateTime fecha,
                            EstadoAlerta estado) {}
