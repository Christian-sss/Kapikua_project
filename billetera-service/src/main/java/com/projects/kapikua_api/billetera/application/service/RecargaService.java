package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.in.DetalleRecarga;
import com.projects.kapikua_api.billetera.application.port.in.NotificacionesProveedorUseCase;
import com.projects.kapikua_api.billetera.application.port.in.RecargarUseCase;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.CanalRecarga;
import com.projects.kapikua_api.billetera.application.port.out.ParametrosCanales;
import com.projects.kapikua_api.billetera.application.port.out.ParametrosTopes;
import com.projects.kapikua_api.billetera.application.port.out.RecargaRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.TransaccionRepositoryPort;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.AcumuladoMensual;
import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.Recarga;
import com.projects.kapikua_api.billetera.domain.model.TipoRecarga;
import com.projects.kapikua_api.billetera.domain.model.TiposTransaccion;
import com.projects.kapikua_api.billetera.domain.service.TopesSBS;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * CU-17 – Recargar saldo. La solicitud pide el código de pago a la red fuera de una transacción de base (RNF-21) y
 * registra la recarga PENDIENTE; la notificación firmada del depósito acredita el saldo y confirma la recarga en una
 * sola transacción.
 */
@Service
public class RecargaService implements RecargarUseCase, NotificacionesProveedorUseCase {
    private final BilleteraRepositoryPort billeteras;
    private final TransaccionRepositoryPort transacciones;
    private final RecargaRepositoryPort recargas;
    private final ParametrosTopes topes;
    private final ParametrosCanales parametros;
    private final CanalRecarga canal;
    private final VigenciaFirma vigenciaFirma;
    private final AcreditadorDepositos acreditador;
    private final Clock clock;

    public RecargaService(BilleteraRepositoryPort billeteras, TransaccionRepositoryPort transacciones,
                          RecargaRepositoryPort recargas, ParametrosTopes topes, ParametrosCanales parametros,
                          CanalRecarga canal, VigenciaFirma vigenciaFirma,
                          AcreditadorDepositos acreditador, Clock clock) {
        this.billeteras = billeteras;
        this.transacciones = transacciones;
        this.recargas = recargas;
        this.topes = topes;
        this.parametros = parametros;
        this.canal = canal;
        this.vigenciaFirma = vigenciaFirma;
        this.acreditador = acreditador;
        this.clock = clock;
    }

    @Override
    public Result<Dinero, ErrorBilletera> maximo(UsuarioId usuarioId) {
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        var b = billetera.get();
        return b.validarRecepcion(false).flatMap(ok -> topes.topesVigentes(LocalDate.now(clock)))
                .map(t -> TipoRecarga.maximo(b, acumuladoDelMes(b), t));
    }

    @Override
    public Result<Long, ErrorBilletera> solicitar(UsuarioId usuarioId, Dinero monto, String referencia) {
        if (!Recarga.referenciaValida(referencia)) return Result.err(new ErrorBilletera.ReferenciaInvalida());
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        var b = billetera.get();

        var existente = recargas.porReferencia(referencia);
        if (existente.isPresent()) {
            return existente.get().getBilleteraId().equals(b.getId())
                    ? Result.ok(existente.get().getId()) : Result.err(new ErrorBilletera.ReferenciaInvalida());
        }

        var ahora = OffsetDateTime.now(clock);
        return topes.topesVigentes(ahora.toLocalDate())
                .flatMap(t -> TopesSBS.validar(TiposTransaccion.RECARGA, b, monto, acumuladoDelMes(b), t))
                .flatMap(ok -> parametros.horasVigencia(ahora.toLocalDate()))
                .flatMap(horas -> {
                    var venceEn = ahora.plusHours(horas);
                    var codigo = canal.generarCodigoPago(referencia, monto, venceEn);
                    if (codigo.isEmpty()) return Result.err(new ErrorBilletera.CanalNoDisponible());
                    var recarga = Recarga.solicitar(b.getId(), monto, referencia, codigo.get(), venceEn, ahora);
                    return Result.ok(recargas.guardar(recarga).getId());
                });
    }

    @Override
    public Optional<DetalleRecarga> detalle(UsuarioId usuarioId, Long recargaId) {
        return billeteras.porUsuario(usuarioId).flatMap(b -> recargas.porId(recargaId)
                .filter(r -> r.getBilleteraId().equals(b.getId()))
                .map(RecargaService::detalleDe));
    }

    @Override
    @Transactional
    public Result<Resultado, ErrorBilletera> depositoRecibido(DepositoNotificado deposito, Instant firmadoEn) {
        var ahora = OffsetDateTime.now(clock);
        var vigencia = vigenciaFirma.verificar(firmadoEn);
        if (vigencia instanceof Result.Err<Void, ErrorBilletera> err) return Result.err(err.error());
        if (!Recarga.referenciaValida(deposito.referenciaProveedor())) {
            return Result.err(new ErrorBilletera.NotificacionInvalida("falta la referencia del proveedor"));
        }
        if (recargas.porReferenciaProveedor(deposito.referenciaProveedor()).isPresent()) {
            return Result.ok(Resultado.YA_PROCESADA);
        }

        var encontrada = Recarga.referenciaValida(deposito.referencia())
                ? recargas.porReferencia(deposito.referencia()) : Optional.<Recarga>empty();
        if (encontrada.isEmpty()) return Result.err(new ErrorBilletera.RecargaNoEncontrada());
        var recarga = encontrada.get();
        if (!recarga.getMonto().equals(deposito.monto())) return Result.err(new ErrorBilletera.MontoNoCoincide());
        return acreditador.registrar(recarga, deposito.referenciaProveedor(), ahora);
    }

    private AcumuladoMensual acumuladoDelMes(Billetera b) {
        var mes = PeriodoMensual.actual(clock);
        return transacciones.acumulado(b.getId(), mes.desde(), mes.hasta());
    }

    private static DetalleRecarga detalleDe(Recarga r) {
        return new DetalleRecarga(r.getId(), r.getMonto(), r.getCodigoPago(), r.getEstado(), r.getVenceEn(),
                r.isPorDevolver(), r.getFecha(), r.getFechaCierre(), r.getTransaccionId());
    }
}
