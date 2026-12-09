package com.projects.kapikua_api.asistente.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/** Reloj de prueba que se puede adelantar (para el día siguiente o para pasar el plazo de conservación). */
class RelojMutable extends Clock {
    private Instant ahora = Instant.parse("2026-12-09T15:00:00Z");
    private final ZoneId zona = ZoneId.of("America/Lima");

    void avanzar(Duration d) { ahora = ahora.plus(d); }

    @Override public ZoneId getZone() { return zona; }
    @Override public Clock withZone(ZoneId z) { return this; }
    @Override public Instant instant() { return ahora; }
}
