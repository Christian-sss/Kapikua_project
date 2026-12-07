package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.domain.service.TopesSBS;

import com.projects.kapikua_api.billetera.application.port.out.ParametrosTopes;
import com.projects.kapikua_api.billetera.application.port.in.OperacionesCreditoUseCase;
import com.projects.kapikua_api.billetera.application.port.in.Cargo;
import com.projects.kapikua_api.billetera.application.port.out.ApartadoRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.TransaccionRepositoryPort;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.AcumuladoMensual;
import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.TipoTransaccion;
import com.projects.kapikua_api.billetera.domain.model.TiposTransaccion;
import com.projects.kapikua_api.billetera.domain.model.Transaccion;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * Lo que Crédito pide a la billetera: desembolsar, apartar para la cuota y cobrar. Siempre dentro de su transacción.
 */
@Service
public class OperacionesCreditoService implements OperacionesCreditoUseCase {
    private final BilleteraRepositoryPort billeteras;
    private final TransaccionRepositoryPort transacciones;
    private final ParametrosTopes topes;
    private final PublicadorTransacciones publicador;
    private final ApartadoRepositoryPort apartados;
    private final Clock clock;

    public OperacionesCreditoService(BilleteraRepositoryPort billeteras, TransaccionRepositoryPort transacciones,
                                     ParametrosTopes topes, PublicadorTransacciones publicador,
                                     ApartadoRepositoryPort apartados, Clock clock) {
        this.billeteras = billeteras;
        this.transacciones = transacciones;
        this.topes = topes;
        this.publicador = publicador;
        this.apartados = apartados;
        this.clock = clock;
    }

    public Result<Void, ErrorBilletera> verificarIngreso(UsuarioId usuarioId, Dinero monto) {
        return prepararDesembolso(usuarioId, monto).map(ingreso -> null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Result<Long, ErrorBilletera> acreditarDesembolso(UsuarioId usuarioId, Dinero monto, String referencia,
                                                            String descripcion) {
        var existente = transacciones.porReferencia(referencia);
        if (existente.isPresent()) return Result.ok(existente.get().id());

        return prepararDesembolso(usuarioId, monto)
                .flatMap(ingreso -> ingreso.billetera().acreditar(monto, ingreso.saldoMaximo(), false)
                        .map(ok -> registrarDesembolso(ingreso.billetera(), monto, referencia, descripcion)));
    }

    private Long registrarDesembolso(Billetera billetera, Dinero monto, String referencia, String descripcion) {
        var guardada = billeteras.guardar(billetera);
        var ahora = OffsetDateTime.now(clock);
        var transaccion = transacciones.registrar(Transaccion.desembolso(guardada, monto, referencia, descripcion, ahora));
        publicador.publicar(transaccion);
        return transaccion.id();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Result<Dinero, ErrorBilletera> apartar(UsuarioId usuarioId, Dinero monto, String referencia) {
        var existente = apartados.porReferencia(referencia);
        if (existente.isPresent()) return Result.ok(existente.get());
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        return billetera.get().apartar(monto).map(apartado -> {
            if (!apartado.esCero()) billeteras.guardar(billetera.get());
            apartados.registrar(referencia, billetera.get().getId(), ApartadoRepositoryPort.Tipo.APARTAR, apartado,
                    OffsetDateTime.now(clock));
            return apartado;
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Result<Dinero, ErrorBilletera> liberarApartado(UsuarioId usuarioId, Dinero monto, String referencia) {
        if (monto.esCero()) return Result.ok(Dinero.CERO);
        var existente = apartados.porReferencia(referencia);
        if (existente.isPresent()) return Result.ok(existente.get());
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        return billetera.get().liberarApartado(monto).map(liberado -> {
            if (!liberado.esCero()) billeteras.guardar(billetera.get());
            apartados.registrar(referencia, billetera.get().getId(), ApartadoRepositoryPort.Tipo.LIBERAR, liberado,
                    OffsetDateTime.now(clock));
            return liberado;
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Result<Cargo, ErrorBilletera> cobrar(UsuarioId usuarioId, Dinero monto, Dinero usarApartado, boolean exigirTodo,
                                                boolean anticipado, String referencia, String descripcion) {
        var existente = transacciones.porReferencia(referencia);
        if (existente.isPresent()) {
            return Result.ok(new Cargo(existente.get().id(), existente.get().monto(), Dinero.CERO, false));
        }
        var encontrada = billeteras.porUsuario(usuarioId);
        if (encontrada.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        var b = encontrada.get();
        var salida = b.validarSalida();
        if (salida instanceof Result.Err<Void, ErrorBilletera> err) return Result.err(err.error());

        var deApartado = menor(menor(usarApartado, b.getSaldoApartado()), monto);
        var deDisponible = menor(monto.restar(deApartado), b.saldoDisponible());
        var cobrado = deApartado.sumar(deDisponible);
        if (exigirTodo && cobrado.menorQue(monto)) return Result.err(new ErrorBilletera.SaldoInsuficiente());
        if (cobrado.esCero()) return Result.ok(Cargo.NADA);

        var tipo = anticipado ? TiposTransaccion.PAGO_ANTICIPADO : TiposTransaccion.PAGO_CUOTA;
        return topes.topesVigentes(LocalDate.now(clock))
                .flatMap(t -> TopesSBS.validar(tipo, b, cobrado, AcumuladoMensual.VACIO, t))
                .flatMap(ok -> b.consumirApartado(deApartado))
                .flatMap(ok -> deDisponible.esCero() ? Result.<ErrorBilletera>ok() : b.debitar(deDisponible))
                .map(ok -> registrarCargo(tipo, b, cobrado, deApartado, referencia, descripcion));
    }

    private Cargo registrarCargo(TipoTransaccion tipo, Billetera b, Dinero cobrado, Dinero deApartado,
                                 String referencia, String descripcion) {
        var guardada = billeteras.guardar(b);
        var ahora = OffsetDateTime.now(clock);
        var transaccion = transacciones.registrar(Transaccion.pagoACredito(tipo, guardada, cobrado, referencia,
                descripcion, ahora));
        publicador.publicar(transaccion);
        return new Cargo(transaccion.id(), cobrado, deApartado, true);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Result<Cargo, ErrorBilletera> reembolsarAval(UsuarioId deudor, UsuarioId aval, Dinero monto,
                                                        String referencia, String descripcion) {
        var existente = transacciones.porReferencia(referencia);
        if (existente.isPresent()) {
            return Result.ok(new Cargo(existente.get().id(), existente.get().monto(), Dinero.CERO, false));
        }
        var origen = billeteras.porUsuario(deudor);
        var destino = billeteras.porUsuario(aval);
        if (origen.isEmpty() || destino.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        var o = origen.get();
        var d = destino.get();
        var tipo = TiposTransaccion.TRANSFERENCIA;
        return topes.topesVigentes(LocalDate.now(clock)).flatMap(t -> {
            var mes = PeriodoMensual.actual(clock);
            var acumulado = transacciones.acumulado(o.getId(), mes.desde(), mes.hasta());
            return TopesSBS.validarEnvio(tipo, o, d, monto, acumulado, t)
                    .flatMap(ok -> o.debitar(monto))
                    .flatMap(ok -> d.acreditar(monto, t.saldoMaximo(), true))
                    .map(ok -> registrarReembolso(tipo, o, d, monto, referencia, descripcion));
        });
    }

    private Cargo registrarReembolso(TipoTransaccion tipo, Billetera origen, Billetera destino, Dinero monto,
                                     String referencia, String descripcion) {
        Billetera origenGuardado;
        Billetera destinoGuardado;
        if (origen.getId() < destino.getId()) {
            origenGuardado = billeteras.guardar(origen);
            destinoGuardado = billeteras.guardar(destino);
        } else {
            destinoGuardado = billeteras.guardar(destino);
            origenGuardado = billeteras.guardar(origen);
        }
        var transaccion = transacciones.registrar(Transaccion.entreBilleteras(tipo, origenGuardado, destinoGuardado,
                monto, referencia, descripcion, OffsetDateTime.now(clock)));
        publicador.publicar(transaccion);
        return new Cargo(transaccion.id(), monto, Dinero.CERO, true);
    }

    private static Dinero menor(Dinero a, Dinero b) {
        return a.menorQue(b) ? a : b;
    }

    private record Ingreso(Billetera billetera, Dinero saldoMaximo) {
    }

    private Result<Ingreso, ErrorBilletera> prepararDesembolso(UsuarioId usuarioId, Dinero monto) {
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        var b = billetera.get();
        return topes.topesVigentes(LocalDate.now(clock))
                .flatMap(t -> TopesSBS.validar(TiposTransaccion.DESEMBOLSO, b, monto, AcumuladoMensual.VACIO, t)
                        .map(ok -> new Ingreso(b, t.saldoMaximo())));
    }
}
