package com.projects.kapikua_api.cumplimiento.application.port.in;

import com.projects.kapikua_api.cumplimiento.domain.model.EstadoReclamo;
import com.projects.kapikua_api.cumplimiento.domain.model.MotivoReclamo;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public record VistaReclamo(Long id, String codigo, MotivoReclamo motivo, String detalle, EstadoReclamo estado,
                           OffsetDateTime fechaRegistro, LocalDate fechaLimite, int diasHabilesRestantes,
                           boolean cercaDelLimite, boolean fueraDePlazo, String prorroga, String respuesta,
                           OffsetDateTime fechaRespuesta, Cliente cliente) {}
