package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.cumplimiento.domain.model.OperacionObservada;

import java.time.OffsetDateTime;
import java.util.List;

public record DetalleAlerta(ResumenAlerta alerta, Long transaccionId, String referencia, List<OperacionObservada> operaciones,
                            String comentario, String revisadoPor, OffsetDateTime fechaRevision,
                            boolean billeteraBloqueada) {}
