package com.projects.kapikua_api.credito.model;

import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class Oferta {
    private final Long id;
    private final Long evaluacionId;
    private final UsuarioId usuarioId;
    private String codigoSolicitudEfa;
    private EstadoOferta estado;
    private CondicionesCredito condiciones;
    private String motivoDenegacion;
    /** Elección del cliente (RN-21): {@code true} con aval, {@code false} sin aval, {@code null} aún no elige. */
    private Boolean conAval;
    private final Vigencia vigencia;
    private final Long version;
    private final List<Aval> avales;

    private Oferta(Long id, Long evaluacionId, UsuarioId usuarioId, String codigoSolicitudEfa, EstadoOferta estado,
                   CondicionesCredito condiciones, String motivoDenegacion, Boolean conAval, Vigencia vigencia,
                   Long version, List<Aval> avales) {
        this.id = id;
        this.evaluacionId = Objects.requireNonNull(evaluacionId);
        this.usuarioId = Objects.requireNonNull(usuarioId);
        this.codigoSolicitudEfa = codigoSolicitudEfa;
        this.estado = Objects.requireNonNull(estado);
        this.condiciones = condiciones;
        this.motivoDenegacion = motivoDenegacion;
        this.conAval = conAval;
        this.vigencia = Objects.requireNonNull(vigencia);
        this.version = version;
        this.avales = new ArrayList<>(avales);
    }

    /**
     * Oferta nueva PENDIENTE_EFA. Si la evaluación no trae opción con aval, queda elegida sin aval y puede ir
     * de inmediato a la entidad aliada; si la trae, el cliente elige.
     */
    public static Oferta crear(
            Long evaluacionId,
            UsuarioId usuarioId,
            boolean ofreceAval,
            OffsetDateTime ahora,
            ZoneId zona,
            int vigenciaDias
    ) {
        return new Oferta(null, evaluacionId, usuarioId, null, EstadoOferta.PENDIENTE_EFA, null, null,
                ofreceAval ? null : Boolean.FALSE, Vigencia.desde(ahora, zona, vigenciaDias), null, List.of());
    }

    public static Oferta reconstituir(
            Long id,
            Long evaluacionId,
            UsuarioId usuarioId,
            String codigoSolicitudEfa,
            String estado,
            CondicionesCredito condiciones,
            String motivoDenegacion,
            Boolean conAval,
            Vigencia vigencia,
            Long version,
            List<Aval> avales
    ) {
        var estadoReconstituido = EstadoOferta.desdeNombre(estado);

        var oferta = new Oferta(id, evaluacionId, usuarioId, codigoSolicitudEfa, estadoReconstituido, condiciones,
                motivoDenegacion, conAval, vigencia, version, avales);

        estadoReconstituido.validarReconstitucion(oferta);

        return oferta;
    }

    public OffsetDateTime finVigencia(ZoneId zona) {
        return vigencia.fin(zona);
    }

    public boolean vigenteEn(OffsetDateTime ahora, ZoneId zona) {
        return vigencia.vigenteEn(ahora, zona);
    }

    public boolean actualizarVencimientos(OffsetDateTime ahora, ZoneId zona, Duration plazoAval) {
        var cambio = false;
        var fin = finVigencia(zona);
        for (var aval : avales) {
            if (!aval.esPendiente()) continue;
            var vencimiento = aval.venceEn(plazoAval, fin);
            if (!ahora.isBefore(vencimiento)) cambio |= aval.rechazar(vencimiento).esOk();
        }
        return (!vigenteEn(ahora, zona) && estado.vencer(this, ahora, fin).esOk()) || cambio;
    }

    /** Invitar a un aval es elegir la oferta con aval (RN-21). */
    public Result<Aval, ErrorCredito> designarAval(UsuarioId avalId, int maxAvales, OffsetDateTime ahora) {
        return estado.verificarGestionAval().flatMap(ignorado -> invitarAval(avalId, maxAvales, ahora));
    }

    /**
     * El cliente continúa con la oferta sin aval: al inicio o cuando sus avales no aceptaron (RN-21). No se puede
     * mientras un aval está por responder ni después de que uno aceptó.
     */
    public Result<Void, ErrorCredito> elegirSinAval() {
        return estado.verificarGestionAval().flatMap(ignorado -> {
            if (Boolean.FALSE.equals(conAval)) return Result.ok();
            if (avales.stream().anyMatch(Aval::enCurso)) return Result.err(new ErrorCredito.AvalEnCurso());
            conAval = Boolean.FALSE;
            return Result.ok();
        });
    }

    private Result<Aval, ErrorCredito> invitarAval(
            UsuarioId avalId,
            int maxAvales,
            OffsetDateTime ahora
    ) {
        if (Boolean.FALSE.equals(conAval)) return Result.err(new ErrorCredito.AvalNoRequerido());
        if (avalId.equals(usuarioId)) return Result.err(new ErrorCredito.AvalMismoDeudor());
        if (avales
                .stream()
                .anyMatch(a -> a
                        .getUsuarioAvalId()
                        .equals(avalId)
                )) {

            return Result.err(new ErrorCredito.AvalYaInvitado());
        }

        if (avales.stream().anyMatch(Aval::enCurso)) return Result.err(new ErrorCredito.AvalEnCurso());
        if (avales.size() >= maxAvales) return Result.err(new ErrorCredito.AvalesAgotados(maxAvales));
        var aval = Aval.invitar(usuarioId, avalId, ahora);
        avales.add(aval);
        conAval = Boolean.TRUE;
        return Result.ok(aval);
    }

    public Result<CambioEstado, ErrorCredito> responderAval(UsuarioId avalId, boolean acepta, int porcentajeRetencion,
                                                            String dispositivo, OffsetDateTime ahora) {
        var invitacion = invitacionPendientePara(avalId);
        if (invitacion.isEmpty()) return Result.err(new ErrorCredito.InvitacionNoEncontrada());
        var aval = invitacion.get();
        return estado.verificarGestionAval().flatMap(ignorado -> acepta
                ? aval.aceptar(porcentajeRetencion, dispositivo, ahora)
                : aval.rechazar(ahora));
    }

    public Optional<Aval> invitacionPendientePara(UsuarioId avalId) {
        return avales.stream().filter(a -> a.getUsuarioAvalId().equals(avalId) && a.esPendiente()).findFirst();
    }

    public Optional<Aval> avalAceptado() {
        return avales.stream().filter(Aval::estaAceptado).findFirst();
    }

    public Optional<Aval> avalAceptadoOActivo() {
        return avales.stream().filter(Aval::tieneGarantia).findFirst();
    }

    public enum Escalamiento { NINGUNO, AVISADO, ACTIVADO }

    public Escalamiento escalarAval(int diasAtraso, int diasAviso, int diasActivacion, OffsetDateTime ahora) {
        var aval = avalAceptadoOActivo();
        if (aval.isEmpty()) return Escalamiento.NINGUNO;
        if (diasAtraso >= diasActivacion && aval.get().activar(ahora).esOk()) return Escalamiento.ACTIVADO;
        if (diasAtraso >= diasAviso && aval.get().avisar(ahora)) return Escalamiento.AVISADO;
        return Escalamiento.NINGUNO;
    }

    public void liberarAval(OffsetDateTime ahora) {
        avalAceptadoOActivo().ifPresent(a -> a.liberar(ahora));
    }

    /** Lo retenido al aval por las cuotas vencidas: deuda del deudor con el aval (RN-33). */
    public void registrarPagoDeAval(Dinero monto) {
        avales.stream().filter(Aval::estaActivado).findFirst().orElseThrow().registrarPagoComoAval(monto);
    }

    /** Aval al que el deudor aún le debe lo que pagó por él. */
    public Optional<Aval> avalConDeuda() {
        return avales.stream().filter(Aval::tieneDeudaPendiente).findFirst();
    }

    /** Registra lo que el deudor reembolsó a su aval; devuelve la deuda que queda. */
    public Result<Dinero, ErrorCredito> registrarReembolsoAval(Dinero monto) {
        return avalConDeuda().<Result<Dinero, ErrorCredito>>map(a -> a.registrarReembolso(monto))
                .orElseGet(() -> Result.err(new ErrorCredito.SinDeudaConAval()));
    }

    public Dinero deudaConAval() {
        return avalConDeuda().map(Aval::deudaPendiente).orElse(Dinero.CERO);
    }

    /** Va a la entidad aliada cuando el cliente eligió sin aval o cuando su aval aceptó. */
    public boolean listaParaEfa() {
        return estado.esperaDecisionEfa() && codigoSolicitudEfa == null
                && (Boolean.FALSE.equals(conAval) || (Boolean.TRUE.equals(conAval) && avalAceptado().isPresent()));
    }

    /** El cliente aún puede elegir entre la oferta con aval y sin aval, o cambiar a sin aval si sus avales no aceptaron. */
    public boolean puedeElegir() {
        return estado.esperaDecisionEfa() && !Boolean.FALSE.equals(conAval) && avalAceptado().isEmpty()
                && avales.stream().noneMatch(Aval::enCurso);
    }

    public boolean eligioConAval() {
        return Boolean.TRUE.equals(conAval);
    }

    public Result<CambioEstado, ErrorCredito> confirmar(String codigoSolicitud, CondicionesCredito condicionesEfa,
                                                        OffsetDateTime ahora) {
        return estado.confirmar(this, codigoSolicitud, condicionesEfa, ahora);
    }

    public Result<CambioEstado, ErrorCredito> denegar(String codigoSolicitud, String motivo, OffsetDateTime ahora) {
        return estado.denegar(this, codigoSolicitud, motivo, ahora);
    }

    public Result<Void, ErrorCredito> verificarAceptable(OffsetDateTime ahora, ZoneId zona) {
        return estado.verificarAceptable(this, ahora, zona);
    }

    public Result<CambioEstado, ErrorCredito> aceptar(OffsetDateTime ahora, ZoneId zona) {
        return estado.aceptar(this, ahora, zona);
    }

    public Result<CambioEstado, ErrorCredito> vencer(OffsetDateTime ahora, ZoneId zona) {
        return estado.vencer(this, ahora, finVigencia(zona));
    }

    Result<CambioEstado, ErrorCredito> confirmarCon(String codigoSolicitud, CondicionesCredito condicionesEfa,
                                                     OffsetDateTime ahora) {
        if (codigoSolicitud == null || codigoSolicitud.isBlank() || condicionesEfa == null) {
            return Result.err(new ErrorCredito.RespuestaEfaInvalida());
        }
        var cambio = cambiarEstado(EstadoOferta.CONFIRMADA, "Confirmada por la entidad aliada", ahora);
        codigoSolicitudEfa = codigoSolicitud;
        condiciones = condicionesEfa;
        return Result.ok(cambio);
    }

    CambioEstado denegarCon(String codigoSolicitud, String motivo, OffsetDateTime ahora) {
        var motivoAplicado = motivo == null || motivo.isBlank() ? "Denegada por la entidad aliada" : motivo;
        var cambio = cambiarEstado(EstadoOferta.DENEGADA, motivoAplicado, ahora);
        codigoSolicitudEfa = codigoSolicitud;
        motivoDenegacion = motivoAplicado;
        return cambio;
    }

    Result<CambioEstado, ErrorCredito> vencerSiCorresponde(OffsetDateTime ahora, OffsetDateTime fin) {
        if (ahora.isBefore(fin)) return Result.err(new ErrorCredito.OfertaAunVigente());
        return Result.ok(cambiarEstado(EstadoOferta.VENCIDA, "Terminó la vigencia de la oferta", fin));
    }

    CambioEstado cambiarEstado(EstadoOferta nuevo, String motivo, OffsetDateTime fecha) {
        var cambio = new CambioEstado(estado.nombre(), nuevo.nombre(), motivo, fecha);
        estado = nuevo;
        return cambio;
    }

    void validarConfirmacion() {
        if (codigoSolicitudEfa == null || condiciones == null) {
            throw new IllegalArgumentException("La oferta requiere el código y las condiciones que confirmó la EFA");
        }
    }

    public boolean enCurso() { return estado.enCurso(); }
    public boolean esperaDecisionEfa() { return estado.esperaDecisionEfa(); }
    public boolean estaConfirmada() { return estado.estaConfirmada(); }
    public boolean estaAceptada() { return estado.estaAceptada(); }

    public Long getId() { return id; }
    public Long getEvaluacionId() { return evaluacionId; }
    public UsuarioId getUsuarioId() { return usuarioId; }
    public String getCodigoSolicitudEfa() { return codigoSolicitudEfa; }
    public String getEstado() { return estado.nombre(); }
    public CondicionesCredito getCondiciones() { return condiciones; }
    public String getMotivoDenegacion() { return motivoDenegacion; }
    public Boolean getConAval() { return conAval; }
    public Vigencia getVigencia() { return vigencia; }
    public OffsetDateTime getFecha() { return vigencia.emitidaEn(); }
    public LocalDate getVigenteHasta() { return vigencia.hasta(); }
    public Long getVersion() { return version; }
    public List<Aval> getAvales() { return Collections.unmodifiableList(avales); }
}
