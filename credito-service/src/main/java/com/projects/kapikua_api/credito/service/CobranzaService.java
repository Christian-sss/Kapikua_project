package com.projects.kapikua_api.credito.service;

import com.projects.kapikua_api.credito.repository.OfertaRepository;
import com.projects.kapikua_api.credito.client.OperacionesBilletera;
import com.projects.kapikua_api.credito.client.OperacionesBilletera.Cargo;
import com.projects.kapikua_api.credito.repository.PrestamoRepository;
import com.projects.kapikua_api.credito.model.ReglasCredito;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.credito.dto.ResumenCobro;
import com.projects.kapikua_api.credito.model.Aval;
import com.projects.kapikua_api.credito.model.Oferta;
import com.projects.kapikua_api.credito.model.Origen;
import com.projects.kapikua_api.credito.model.Prestamo;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.EjecutorTransaccional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@Service
public class CobranzaService {
    private static final Logger log = LoggerFactory.getLogger(CobranzaService.class);

    private final PrestamoRepository prestamos;
    private final OfertaRepository ofertas;
    private final OperacionesBilletera billetera;
    private final SoporteOfertas soporte;
    private final CierreCobranza cierre;
    private final PublicadorCredito publicador;
    private final EjecutorTransaccional ejecutor;
    private final Clock clock;

    CobranzaService(PrestamoRepository prestamos, OfertaRepository ofertas, OperacionesBilletera billetera,
                    SoporteOfertas soporte, CierreCobranza cierre, PublicadorCredito publicador,
                    EjecutorTransaccional ejecutor, Clock clock) {
        this.prestamos = prestamos;
        this.ofertas = ofertas;
        this.billetera = billetera;
        this.soporte = soporte;
        this.cierre = cierre;
        this.publicador = publicador;
        this.ejecutor = ejecutor;
        this.clock = clock;
    }

    /**
     * Retención sobre un cobro recibido, en este orden: la cuota de la semana del propio préstamo (RN-22); después,
     * el reembolso al aval si el deudor le debe (RN-33); y si no, la retención como aval de otro deudor (RN-25).
     * <p>
     * {@code yaApartado} es lo que billetera apartó en la transacción del cobro con la retención activa (CU-06). Aquí se
     * ajusta a lo que la cuota necesita: el sobrante se libera y, si faltara (por ejemplo, sin retención configurada),
     * se aparta la diferencia. Ambas llamadas llevan una referencia de la venta, así que un reintento no las repite.
     */
    public void aplicarRetencion(
            UsuarioId usuarioId,
            Long transaccionVentaId,
            Dinero cobro,
            Dinero yaApartado
    ) {
        if (prestamos.ventaYaRetenida(transaccionVentaId))
            return;


        var ahora = soporte.ahora();

        var propio = prestamos.activoDe(usuarioId);
        if (propio.isPresent()) {
            var p = propio.get();
            var monto = p.montoARetener(cobro);
            var apartado = ajustarApartado(usuarioId, transaccionVentaId, monto, yaApartado);
            if (!apartado.esCero()) {
                var retencion = p.registrarRetencion(transaccionVentaId, apartado, ahora);
                if (retencion instanceof Result.Err<Dinero, ErrorCredito> err) {
                    throw new IllegalStateException(err.error().mensaje());
                }
                prestamos.guardar(p);
                return;
            }
        } else {
            liberar(usuarioId, yaApartado, transaccionVentaId);
        }

        if (reembolsarAlAval(usuarioId, transaccionVentaId, cobro, ahora)) return;

        for (var prestamoId : prestamos.idsConAvalActivadoDe(usuarioId)) {
            var p = prestamos.porId(prestamoId).orElseThrow();
            var vencido = p.totalVencido();
            var oferta = ofertas.porId(p.getOfertaId()).orElseThrow();
            var aval = oferta.avalAceptadoOActivo().filter(Aval::estaActivado);

            if (vencido.esCero() || aval.isEmpty()) continue;

            var porcentaje = Dinero.de(cobro.valor().multiply(BigDecimal.valueOf(aval.get().getPorcentajeRetencionAutorizado()))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_EVEN));

            var monto = porcentaje.menorQue(vencido) ? porcentaje : vencido;

            if (monto.esCero()) continue;
            
            // Un cargo repetido (nuevo = false) también se registra: si esta venta ya estuviera registrada,
            // ventaYaRetenida habría cortado arriba, así que el intento anterior cobró pero no llegó a guardarse.
            var cargo = billetera.cobrar(usuarioId, monto, Dinero.CERO, false, false,
                    "AVAL-" + transaccionVentaId + "-" + prestamoId, "Retención como aval del crédito " + p.getCodigoCreditoEfa());
            if (!(cargo instanceof Result.Ok<Cargo, ErrorCredito> ok) || ok.valor().cobrado().esCero()) continue;

            oferta.registrarPagoDeAval(ok.valor().cobrado());
            ofertas.guardar(oferta);

            var primeraVencida = p.cuotasVencidas().getFirst().getId();

            var resultado = p.registrarRetencionDeAval(
                  primeraVencida, transaccionVentaId, ok.valor().cobrado(), ahora)
                    .flatMap(retencion -> p.aplicarPago(
                            p.cuotasVencidas(),
                            ok.valor().cobrado(),
                            false,
                            ok.valor().transaccionId(),
                            Origen.AVAL,
                            true,
                            LocalDate.now(clock),
                            ahora
                    ))
                    .flatMap(sobrante -> cierre.cerrar(p, sobrante, "LIB-AVAL-" + transaccionVentaId + "-" + prestamoId));
            if (resultado instanceof Result.Err<Boolean, ErrorCredito> err) {
                throw new IllegalStateException(err.error().mensaje());
            }
            return;
        }
    }

    /**
     * Deja apartado para la cuota lo que pide {@code monto}: libera lo que billetera apartó de más o aparta lo que
     * falta (hasta el saldo disponible, como antes). Devuelve lo que queda apartado por esta venta.
     */
    private Dinero ajustarApartado(UsuarioId usuarioId, Long transaccionVentaId, Dinero monto, Dinero yaApartado) {
        if (yaApartado.mayorQue(monto)) {
            liberar(usuarioId, yaApartado.restar(monto), transaccionVentaId);
            return monto;
        }
        if (monto.mayorQue(yaApartado)) {
            return yaApartado.sumar(billetera.apartar(usuarioId, monto.restar(yaApartado), "RET-APA-" + transaccionVentaId));
        }
        return yaApartado;
    }

    /** Devuelve al saldo disponible lo que billetera apartó de una venta y no le toca a la cuota. */
    private void liberar(UsuarioId usuarioId, Dinero monto, Long transaccionVentaId) {
        if (monto.esCero()) return;
        if (billetera.liberarApartado(usuarioId, monto, "RET-LIB-" + transaccionVentaId)
                instanceof Result.Err<Void, ErrorCredito> err) {
            throw new IllegalStateException("No se pudo liberar lo apartado de la venta " + transaccionVentaId + ": "
                    + err.error().mensaje());
        }
    }

    /**
     * RN-33: después de cubrir la cuota de la semana, se transfiere al aval lo retenido del cobro hasta saldar la
     * deuda; si el préstamo ya está pagado, todo lo retenido va al aval.
     */
    private boolean reembolsarAlAval(UsuarioId deudor, Long transaccionVentaId, Dinero cobro,
                                     OffsetDateTime ahora) {
        var ofertaId = ofertas.conDeudaConAvalDe(deudor);
        if (ofertaId.isEmpty()) return false;
        var oferta = ofertas.porId(ofertaId.get()).orElseThrow();
        var p = prestamos.deOferta(ofertaId.get()).orElseThrow();
        var deuda = oferta.deudaConAval();
        var porcentaje = p.porcentajeDe(cobro);
        var monto = porcentaje.menorQue(deuda) ? porcentaje : deuda;
        if (monto.esCero()) return false;
        var aval = oferta.avalConDeuda().orElseThrow();
        // Como en la retención del aval: un reembolso repetido de esta venta es uno que no llegó a registrarse.
        var cargo = billetera.reembolsarAval(deudor, aval.getUsuarioAvalId(), monto, "REEMB-" + transaccionVentaId,
                "Reembolso al aval del crédito " + p.getCodigoCreditoEfa());
        if (!(cargo instanceof Result.Ok<Cargo, ErrorCredito> ok)) return false;
        registrarReembolso(oferta, p, ok.valor().cobrado(), transaccionVentaId, ahora);
        return true;
    }

    /**
     * El deudor reembolsa por adelantado a su aval (RN-33): {@code monto} o, si es nulo, toda la deuda. Tiene que
     * alcanzarle el saldo disponible.
     */
    public Result<Dinero, ErrorCredito> reembolsarAvalPorAdelantado(UsuarioId deudor, Dinero monto) {
        return ejecutor.ejecutarResultado(() -> {
            var ofertaId = ofertas.conDeudaConAvalDe(deudor);
            if (ofertaId.isEmpty()) return Result.<Dinero, ErrorCredito>err(new ErrorCredito.SinDeudaConAval());
            var oferta = ofertas.porId(ofertaId.get()).orElseThrow();
            var p = prestamos.deOferta(ofertaId.get()).orElseThrow();
            var aval = oferta.avalConDeuda().orElseThrow();
            var aPagar = monto == null ? aval.deudaPendiente() : monto;
            if (aPagar.esCero() || aPagar.mayorQue(aval.deudaPendiente())) {
                return Result.<Dinero, ErrorCredito>err(new ErrorCredito.ReembolsoInvalido(aval.deudaPendiente().toString()));
            }
            // La referencia lleva lo ya reembolsado: si billetera la ve repetida, ese reembolso no llegó a anotarse
            // aquí (de haberse anotado, la referencia sería otra), así que se anota sin volver a transferir.
            var referencia = "REEMB-ADEL-" + aval.getId() + "-" + aval.getMontoReembolsado().valor().toPlainString();
            return billetera.reembolsarAval(deudor, aval.getUsuarioAvalId(), aPagar, referencia,
                            "Reembolso por adelantado al aval del crédito " + p.getCodigoCreditoEfa())
                    .map(cargo -> {
                        registrarReembolso(oferta, p, cargo.cobrado(), null, soporte.ahora());
                        return oferta.deudaConAval();
                    });
        });
    }

    /**
     * Anota el reembolso en el aval y, si salió de la retención de una venta, la retención REEMBOLSO_AVAL de esa
     * venta. El pago por adelantado no es retención: solo queda la transferencia y lo reembolsado.
     */
    private void registrarReembolso(Oferta oferta, Prestamo p, Dinero monto, Long transaccionVentaId,
                                    OffsetDateTime ahora) {
        var restante = oferta.registrarReembolsoAval(monto);
        if (restante instanceof Result.Err<Dinero, ErrorCredito> err) {
            throw new IllegalStateException(err.error().mensaje());
        }
        ofertas.guardar(oferta);
        if (transaccionVentaId != null) {
            p.registrarReembolsoAval(transaccionVentaId, monto, ahora);
            prestamos.guardar(p);
        }
        if (oferta.deudaConAval().esCero() && p.estaPagado()) publicador.avalReembolsado(p);
    }

    private record Conteo(
            int cuotasCobradas,
            Dinero cobrado,
            boolean enMora,
            boolean avisoAval,
            boolean avalActivado,
            boolean pagado) {}



    /** CU-13: referencia del cobro de una cuota en billetera; la misma todo el día, así un reintento no cobra dos veces. */
    static String referenciaCuota(Long cuotaId, LocalDate fecha) {
        return "CUO-" + cuotaId + "-" + fecha;
    }

    public ResumenCobro ejecutarCobroDiario(LocalDate hoy) {
        var reglasR = soporte.reglas();
        if (!(reglasR instanceof Result.Ok<ReglasCredito, ErrorCredito> okReglas)) {
            log.error("Cobro diario cancelado: faltan parámetros de cobranza");
            return new ResumenCobro(0, 0, 0, Dinero.CERO, 0, 0, 0, 0, 1);
        }
        var reglas = okReglas.valor();

        var ofertasActualizadas = 0;
        for (var id : ofertas.idsConVencimientos(hoy, soporte.ahora().minus(reglas.plazoRespuestaAval()))) {
            if (soporte.actualizada(id, null).esOk()) ofertasActualizadas++;
        }

        var revisados = 0;
        var cuotas = 0;
        var cobrado = Dinero.CERO;
        var enMora = 0;
        var avisos = 0;
        var activados = 0;
        var pagados = 0;
        var errores = 0;

        for (var id : prestamos.idsConCobroPendiente(hoy)) {
            try {
                switch (ejecutor.ejecutarResultado(() -> procesar(id, hoy, reglas))) {
                    case Result.Err<Conteo, ErrorCredito>(var error) -> {
                        errores++;
                        log.error("No se pudo procesar el cobro del préstamo {}: {}", id, error.mensaje());
                    }
                    case Result.Ok<Conteo, ErrorCredito>(var c) -> {
                        revisados++;
                        cuotas += c.cuotasCobradas();
                        cobrado = cobrado.sumar(c.cobrado());
                        if (c.enMora()) enMora++;
                        if (c.avisoAval()) avisos++;
                        if (c.avalActivado()) activados++;
                        if (c.pagado()) pagados++;
                    }
                }
            } catch (RuntimeException e) {
                errores++;
                log.error("No se pudo procesar el cobro del préstamo {}", id, e);
            }
        }
        var resumen = new ResumenCobro(ofertasActualizadas, revisados, cuotas, cobrado, enMora, avisos, activados,
                pagados, errores);
        log.info("Cobro diario del {}: {}", hoy, resumen);
        return resumen;
    }

    private Result<Conteo, ErrorCredito> procesar(Long prestamoId, LocalDate hoy, ReglasCredito reglas) {

        var p = prestamos.porId(prestamoId).orElseThrow();
        if (!p.estaActivo()) return Result.ok(new Conteo(0, Dinero.CERO, false, false, false, false));
        var ahora = soporte.ahora();
        p.actualizarMora(hoy, reglas.tasaMoratoriaMaxima());

        var cobradas = 0;
        var total = Dinero.CERO;
        var sobrante = Dinero.CERO;
        if (p.isCargoAutorizado()) {
            for (var cuota : List.copyOf(p.cuotasPorCobrarAl(hoy))) {
                var pendiente = cuota.pendiente();
                if (pendiente.esCero()) continue;
                var cargo = billetera.cobrar(p.getUsuarioId(), pendiente, cuota.getMontoApartado(), false, false,
                        referenciaCuota(cuota.getId(), hoy),
                        "Cuota " + cuota.getNumero() + " del crédito " + p.getCodigoCreditoEfa());
                if (!(cargo instanceof Result.Ok<Cargo, ErrorCredito> ok) || ok.valor().cobrado().esCero()) continue;
                // Repetido y ya registrado: el cobro de hoy ya está. Repetido sin registrar: se registra ahora.
                if (!ok.valor().nuevo() && prestamos.pagoRegistrado(ok.valor().transaccionId())) continue;
                switch (p.aplicarPago(List.of(cuota), ok.valor().cobrado(), true,
                        ok.valor().transaccionId(), Origen.DEUDOR, true, hoy, ahora)) {
                    case Result.Err<Dinero, ErrorCredito>(var error) -> {
                        return Result.err(error);
                    }
                    case Result.Ok<Dinero, ErrorCredito>(var sobranteCuota) -> sobrante = sobrante.sumar(sobranteCuota);
                }
                if (cuota.getMontoPagado().equals(cuota.total())) cobradas++;
                total = total.sumar(ok.valor().cobrado());
            }
        }
        var dias = p.revisarAtraso(hoy, ahora);

        var escalamiento = Oferta.Escalamiento.NINGUNO;
        if (dias > 0) {
            var oferta = ofertas.porId(p.getOfertaId()).orElseThrow();
            escalamiento = oferta.escalarAval(dias, reglas.diasAvisoAval(), reglas.diasActivacionAval(), ahora);
            if (escalamiento != Oferta.Escalamiento.NINGUNO) ofertas.guardar(oferta);
        }
        return switch (cierre.cerrar(p, sobrante, "LIB-COBRO-" + p.getId() + "-" + hoy)) {
            case Result.Err<Boolean, ErrorCredito>(var error) -> Result.err(error);
            case Result.Ok<Boolean, ErrorCredito>(var pagado) -> {
                if (dias > 0) publicador.atrasoDetectado(p, dias);
                yield Result.ok(new Conteo(cobradas, total, dias > 0, escalamiento == Oferta.Escalamiento.AVISADO,
                        escalamiento == Oferta.Escalamiento.ACTIVADO, pagado));
            }
        };
    }
}
