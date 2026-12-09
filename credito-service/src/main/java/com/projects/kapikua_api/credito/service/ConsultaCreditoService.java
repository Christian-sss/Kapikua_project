package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.client.ClientesCredito;
import com.projects.kapikua_api.credito.repository.OfertaRepository;
import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.credito.model.ReglasCredito;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.dto.AvalVista;
import com.projects.kapikua_api.credito.dto.DeudaConAval;
import com.projects.kapikua_api.credito.dto.DetalleOferta;
import com.projects.kapikua_api.credito.dto.DetallePrestamo;
import com.projects.kapikua_api.credito.dto.Garantia;
import com.projects.kapikua_api.credito.dto.InvitacionPendiente;
import com.projects.kapikua_api.credito.dto.PanelCredito;
import com.projects.kapikua_api.credito.dto.PrestamoParaAsistente;
import com.projects.kapikua_api.credito.model.Aval;
import com.projects.kapikua_api.credito.model.Oferta;
import com.projects.kapikua_api.credito.model.Prestamo;
import com.projects.kapikua_api.credito.dto.ResultadoEvaluacion;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

@Service
public class ConsultaCreditoService {
    private final SoporteOfertas soporte;
    private final OfertaRepository ofertas;
    private final PrestamoRepository prestamos;
    private final ClientesCredito clientes;
    private final Clock clock;

    ConsultaCreditoService(SoporteOfertas soporte, OfertaRepository ofertas, PrestamoRepository prestamos,
                            ClientesCredito clientes, Clock clock) {
        this.soporte = soporte;
        this.ofertas = ofertas;
        this.prestamos = prestamos;
        this.clientes = clientes;
        this.clock = clock;
    }

    public PanelCredito panel(UsuarioId usuarioId) {
        var prestamo = prestamos.activoDe(usuarioId).map(this::detalle).orElse(null);
        DetalleOferta oferta = null;
        var ultima = ofertas.ultimaDe(usuarioId);
        if (ultima.isPresent() && !ultima.get().estaAceptada()) {
            var r = oferta(usuarioId, ultima.get().getId());
            if (r instanceof Result.Ok<DetalleOferta, ErrorCredito> ok) oferta = ok.valor();
        }
        var plazo = plazoAval();
        var invitaciones = ofertas.conInvitacionPendientePara(usuarioId).stream()
                .map(o -> soporte.actualizada(o.getId(), usuarioId))
                .flatMap(r -> r instanceof Result.Ok<Oferta, ErrorCredito> ok ? Stream.of(ok.valor()) : Stream.empty())
                .flatMap(o -> o.invitacionPendientePara(usuarioId).stream().map(a -> new InvitacionPendiente(o.getId(),
                        clientes.nombreEnmascarado(o.getUsuarioId()), montoSugerido(o),
                        a.venceEn(plazo, o.finVigencia(clock.getZone())))))
                .toList();
        var garantias = prestamos.idsRespaldadosOConReembolsoPendiente(usuarioId).stream()
                .map(prestamos::porId).flatMap(Optional::stream)
                .flatMap(p -> ofertas.porId(p.getOfertaId()).stream()
                        .flatMap(o -> o.getAvales().stream())
                        .filter(a -> a.getUsuarioAvalId().equals(usuarioId)
                                && (a.tieneGarantia() || a.tieneDeudaPendiente()))
                        .limit(1)
                        .map(aval -> new Garantia(p.getId(), clientes.nombreEnmascarado(p.getUsuarioId()),
                                aval.getEstado(), p.getEstado(), p.getMonto(), p.cuotasVencidas().size(),
                                p.totalVencido(), aval.getFechaAviso(), aval.getMontoPagado(),
                                aval.getMontoReembolsado())))
                .toList();
        var ultimo = prestamo == null ? prestamos.ultimoDe(usuarioId) : Optional.<Prestamo>empty();
        var pendiente = ultimo.filter(Prestamo::estaPendienteDeDesembolso).isPresent();
        var anulado = ultimo.filter(p -> p.getEstado().equals("ANULADO")
                && ultima.map(o -> o.getId().equals(p.getOfertaId())).orElse(false)).isPresent();
        return new PanelCredito(prestamo, oferta, invitaciones, garantias, deudaConAval(usuarioId), pendiente, anulado);
    }

    /** ADR-22: el préstamo activo con sus cuotas para asistente-service, sin datos del aval. */
    public Optional<PrestamoParaAsistente> prestamoParaAsistente(UsuarioId usuarioId) {
        return prestamos.activoDe(usuarioId).map(p -> new PrestamoParaAsistente(p.getId(), p.getEstado(),
                p.getMonto().valor(), p.getTea(), p.getTcea(), p.capitalPendiente().valor(), p.totalApartado().valor(),
                p.cuotasVencidas().size(), p.totalVencido().valor(),
                p.getCuotas().stream().filter(c -> !"ANULADA".equals(c.getEstado()))
                        .map(c -> new PrestamoParaAsistente.Cuota(c.getNumero(), c.getFechaVencimiento(),
                                c.total().valor(), c.getMontoPagado().valor(), c.pendiente().valor(), c.getEstado()))
                        .toList()));
    }

    private DeudaConAval deudaConAval(UsuarioId deudor) {
        return ofertas.conDeudaConAvalDe(deudor).flatMap(ofertas::porId).flatMap(Oferta::avalConDeuda)
                .map(a -> new DeudaConAval(clientes.nombreEnmascarado(a.getUsuarioAvalId()), a.getMontoPagado(),
                        a.getMontoReembolsado(), a.deudaPendiente()))
                .orElse(null);
    }

    public Result<DetalleOferta, ErrorCredito> oferta(UsuarioId usuarioId, Long ofertaId) {
        return soporte.actualizada(ofertaId, usuarioId).flatMap(o -> o.getUsuarioId().equals(usuarioId)
                ? soporte.evaluacionDe(o).map(e -> detalleDeOferta(o, e))
                : Result.err(new ErrorCredito.OfertaNoEncontrada()));
    }

    private DetalleOferta detalleDeOferta(Oferta o, ResultadoEvaluacion e) {
        var plazo = plazoAval();
        var avales = o.getAvales().stream().map(a -> new AvalVista(clientes.nombreEnmascarado(a.getUsuarioAvalId()),
                a.getEstado(), a.esPendiente() ? a.venceEn(plazo, o.finVigencia(clock.getZone())) : null))
                .toList();
        var confirmada = o.getCondiciones() != null;
        var c = e.condicionesElegidas(o.eligioConAval());
        var conAval = e.condicionesConAval();
        return new DetalleOferta(o.getId(), o.getEstado(), e.recomendacion(), e.motivo(),
                confirmada ? o.getCondiciones().monto() : c.monto(),
                confirmada ? o.getCondiciones().cuotas() : c.cuotas(),
                confirmada ? o.getCondiciones().tea() : c.tea(),
                confirmada ? o.getCondiciones().cuota() : c.cuota(),
                confirmada, e.condiciones().monto(), e.condiciones().cuota(),
                conAval.map(x -> x.monto()).orElse(null),
                conAval.map(x -> x.cuota()).orElse(null),
                o.getConAval(), avales, o.getVigenteHasta(), o.getMotivoDenegacion(),
                e.ofreceAval() && o.puedeElegir(),
                o.listaParaEfa(),
                o.estaConfirmada(),
                o.getCondiciones());
    }

    private DetallePrestamo detalle(Prestamo p) {
        var aval = ofertas.porId(p.getOfertaId()).flatMap(Oferta::avalAceptadoOActivo)
                .map(a -> clientes.nombreEnmascarado(a.getUsuarioAvalId()) + " (" + a.getEstado().toLowerCase(Locale.ROOT) + ")")
                .orElse(null);
        return new DetallePrestamo(p.getId(), p.getEstado(), p.getCodigoCreditoEfa(), p.getMonto(), p.getTea(),
                p.getTcea(), p.getPorcentajeRetencion(), p.capitalPendiente(), p.getConstancia(), aval, p.getCuotas(),
                p.isCargoAutorizado(), p.totalApartado(), p.cuotasVencidas().size(), p.totalVencido());
    }

    private Dinero montoSugerido(Oferta o) {
        return soporte.evaluacionDe(o) instanceof Result.Ok<ResultadoEvaluacion, ErrorCredito> ok
                ? ok.valor().condiciones().monto() : Dinero.CERO;
    }

    private Duration plazoAval() {
        return soporte.reglas() instanceof Result.Ok<ReglasCredito, ErrorCredito> ok
                ? ok.valor().plazoRespuestaAval() : Duration.ofHours(48);
    }
}
