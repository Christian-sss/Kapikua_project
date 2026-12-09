package com.projects.kapikua_api.cumplimiento.application.port.out;

import com.projects.kapikua_api.cumplimiento.domain.model.Alerta;
import com.projects.kapikua_api.cumplimiento.domain.model.ReglaAlerta;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface AlertaRepositoryPort {
    /** {@code false} si ya existía una alerta con la misma referencia y regla (no se duplica). */
    boolean registrar(Alerta alerta);

    Map<ReglaAlerta, OffsetDateTime> ultimasPorRegla(Long billeteraId);

    /** Referencia y detalle de cada alerta de conciliación, la más reciente primero (para el reporte de CU-19). */
    record DiferenciaRegistrada(String referencia, String detalle) {}

    List<DiferenciaRegistrada> diferenciasConciliacion();

    Optional<Alerta> porId(Long id);

    List<Alerta> pendientes();

    List<Alerta> revisadas(int limite);

    /** {@code false} si otra persona la revisó antes (solo se guarda sobre una alerta PENDIENTE). */
    boolean guardarRevision(Alerta alerta);
}
