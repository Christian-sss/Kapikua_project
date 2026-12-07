package com.projects.kapikua_api;

import com.projects.kapikua_api.credito.client.OperacionesBilletera;
import com.projects.kapikua_api.credito.error.ErrorCredito;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.parametros.ParametrosCliente;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * En producción créditos opera la billetera por REST en billetera-service (BilleteraCliente). Las pruebas de
 * integración de credito-service no levantan ese servicio: este doble hace lo mismo, con las mismas reglas que importan a
 * créditos (saldo disponible, saldo máximo, idempotencia por la referencia, retención activa), sobre las tablas
 * {@code billetera.*} que el script base deja en la base de prueba. La conducta real de billetera se prueba en
 * billetera-service.
 */
@Component
@Primary
public class BilleteraDePrueba implements OperacionesBilletera {
    record Retencion(int porcentaje, Long prestamoId) {}

    record Fila(Long id, BigDecimal saldo, BigDecimal apartado, BigDecimal transito, String estado) {
        BigDecimal disponible() {
            return saldo.subtract(apartado).subtract(transito);
        }
    }

    private final JdbcClient jdbc;
    private final ParametrosCliente parametros;
    private final Clock clock;
    private final Map<String, Dinero> apartadosPorReferencia = new ConcurrentHashMap<>();
    private final Map<Long, Retencion> retenciones = new ConcurrentHashMap<>();
    /** Saga del desembolso (fase 7): billetera-service caído o que rechaza el abono. */
    public enum FalloDesembolso { NINGUNO, CAIDA, RECHAZO }
    private volatile FalloDesembolso falloDesembolso = FalloDesembolso.NINGUNO;

    BilleteraDePrueba(JdbcClient jdbc, ParametrosCliente parametros, Clock clock) {
        this.jdbc = jdbc;
        this.parametros = parametros;
        this.clock = clock;
    }

    @Override
    public Result<Void, ErrorCredito> verificarIngreso(UsuarioId usuarioId, Dinero monto) {
        if (falloDesembolso == FalloDesembolso.CAIDA) return Result.err(new ErrorCredito.BilleteraNoDisponible());
        var b = fila(usuarioId);
        if (b.isEmpty()) return Result.err(new ErrorCredito.DesembolsoNoPermitido("No encontramos tu billetera."));
        if (b.get().estado().equals("BLOQUEADA")) {
            return Result.err(new ErrorCredito.DesembolsoNoPermitido("La billetera está bloqueada."));
        }
        if (b.get().saldo().add(monto.valor()).compareTo(saldoMaximo()) > 0) {
            return Result.err(new ErrorCredito.DesembolsoNoPermitido("Tu saldo superaría el máximo permitido."));
        }
        return Result.ok();
    }

    public void fallarDesembolsos(FalloDesembolso fallo) {
        falloDesembolso = fallo;
    }

    @Override
    public Result<Long, ErrorCredito> acreditarDesembolso(UsuarioId usuarioId, Dinero monto, String referencia,
                                                          String descripcion) {
        switch (falloDesembolso) {
            case CAIDA -> { return Result.err(new ErrorCredito.BilleteraNoDisponible()); }
            case RECHAZO -> { return Result.err(new ErrorCredito.DesembolsoNoPermitido("La billetera está bloqueada.")); }
            case NINGUNO -> { }
        }
        var existente = transaccion(referencia);
        if (existente.isPresent()) return Result.ok(existente.get());
        return verificarIngreso(usuarioId, monto).map(ok -> {
            var b = fila(usuarioId).orElseThrow();
            var tx = registrar("DESEMBOLSO", monto.valor(), referencia, descripcion);
            mover(tx, b.id(), monto.valor());
            return tx;
        });
    }

    @Override
    public Optional<UsuarioId> usuarioPorCelular(String celular) {
        return jdbc.sql("select usuario_id from billetera.billetera where numero_celular = :c").param("c", celular)
                .query(Long.class).optional().map(UsuarioId::new);
    }

    @Override
    public Dinero apartar(UsuarioId usuarioId, Dinero monto, String referencia) {
        return apartadosPorReferencia.computeIfAbsent(referencia, r -> {
            var b = fila(usuarioId).filter(f -> f.estado().equals("ACTIVA"));
            if (b.isEmpty()) return Dinero.CERO;
            var posible = monto.valor().min(b.get().disponible());
            jdbc.sql("update billetera.billetera set saldo_apartado = saldo_apartado + :m, version = version + 1 where id = :id")
                    .param("m", posible).param("id", b.get().id()).update();
            return Dinero.de(posible);
        });
    }

    @Override
    public Result<Void, ErrorCredito> liberarApartado(UsuarioId usuarioId, Dinero monto, String referencia) {
        if (monto.esCero()) return Result.ok();
        var b = fila(usuarioId);
        if (b.isEmpty()) return Result.err(new ErrorCredito.OperacionBilleteraNoPermitida("No encontramos tu billetera."));
        apartadosPorReferencia.computeIfAbsent(referencia, r -> {
            var liberado = monto.valor().min(b.get().apartado());
            jdbc.sql("update billetera.billetera set saldo_apartado = saldo_apartado - :m, version = version + 1 where id = :id")
                    .param("m", liberado).param("id", b.get().id()).update();
            return Dinero.de(liberado);
        });
        return Result.ok();
    }

    @Override
    public Result<Cargo, ErrorCredito> cobrar(UsuarioId usuarioId, Dinero monto, Dinero usarApartado, boolean exigirTodo,
                                              boolean anticipado, String referencia, String descripcion) {
        var existente = transaccion(referencia);
        if (existente.isPresent()) return Result.ok(new Cargo(existente.get(), monto, Dinero.CERO, false));
        var encontrada = fila(usuarioId);
        if (encontrada.isEmpty()) return Result.err(new ErrorCredito.OperacionBilleteraNoPermitida("No encontramos tu billetera."));
        var b = encontrada.get();
        if (!b.estado().equals("ACTIVA")) return Result.err(new ErrorCredito.OperacionBilleteraNoPermitida("La billetera no está activa."));
        var deApartado = usarApartado.valor().min(b.apartado()).min(monto.valor());
        var deDisponible = monto.valor().subtract(deApartado).min(b.disponible());
        var cobrado = deApartado.add(deDisponible);
        if (exigirTodo && cobrado.compareTo(monto.valor()) < 0) {
            return Result.err(new ErrorCredito.SaldoInsuficienteParaPagar(monto.toString()));
        }
        if (cobrado.signum() == 0) return Result.ok(new Cargo(null, Dinero.CERO, Dinero.CERO, false));
        var tx = registrar(anticipado ? "PAGO_ANTICIPADO" : "PAGO_CUOTA", cobrado, referencia, descripcion);
        jdbc.sql("update billetera.billetera set saldo_apartado = saldo_apartado - :a where id = :id")
                .param("a", deApartado).param("id", b.id()).update();
        mover(tx, b.id(), cobrado.negate());
        return Result.ok(new Cargo(tx, Dinero.de(cobrado), Dinero.de(deApartado), true));
    }

    @Override
    public Result<Cargo, ErrorCredito> reembolsarAval(UsuarioId deudor, UsuarioId aval, Dinero monto, String referencia,
                                                      String descripcion) {
        var existente = transaccion(referencia);
        if (existente.isPresent()) return Result.ok(new Cargo(existente.get(), monto, Dinero.CERO, false));
        var origen = fila(deudor);
        var destino = fila(aval);
        if (origen.isEmpty() || destino.isEmpty()) {
            return Result.err(new ErrorCredito.OperacionBilleteraNoPermitida("No encontramos la billetera."));
        }
        if (!origen.get().estado().equals("ACTIVA") || origen.get().disponible().compareTo(monto.valor()) < 0) {
            return Result.err(new ErrorCredito.SaldoInsuficienteParaPagar(monto.toString()));
        }
        var tx = registrar("TRANSFERENCIA", monto.valor(), referencia, descripcion);
        mover(tx, origen.get().id(), monto.valor().negate());
        mover(tx, destino.get().id(), monto.valor());
        return Result.ok(new Cargo(tx, monto, Dinero.CERO, true));
    }

    @Override
    public Result<Void, ErrorCredito> configurarRetencion(UsuarioId usuarioId, int porcentaje, Long prestamoId) {
        retenciones.put(usuarioId.valor(), new Retencion(porcentaje, prestamoId));
        return Result.ok();
    }

    @Override
    public Result<Void, ErrorCredito> desactivarRetencion(UsuarioId usuarioId, Long prestamoId) {
        retenciones.computeIfPresent(usuarioId.valor(), (u, r) -> r.prestamoId().equals(prestamoId) ? null : r);
        return Result.ok();
    }

    /**
     * Un pago a negocio de {@code comprador} a {@code negocio}, como lo registra billetera-service: mueve el saldo y, en
     * la misma transacción, aparta el porcentaje de la retención activa del negocio. Devuelve la transacción y lo
     * apartado, que es lo que viaja en {@code CobroRecibido}.
     */
    public Venta pagarANegocio(UsuarioId comprador, UsuarioId negocio, Dinero monto) {
        var origen = fila(comprador).orElseThrow();
        var destino = fila(negocio).orElseThrow();
        if (origen.disponible().compareTo(monto.valor()) < 0) throw new IllegalStateException("Sin saldo para pagar");
        var tx = registrar("PAGO_NEGOCIO", monto.valor(), java.util.UUID.randomUUID().toString(), "Pago a negocio");
        mover(tx, origen.id(), monto.valor().negate());
        mover(tx, destino.id(), monto.valor());
        var retencion = retenciones.get(negocio.valor());
        var apartado = retencion == null ? Dinero.CERO
                : apartar(negocio, Dinero.de(monto.valor().multiply(BigDecimal.valueOf(retencion.porcentaje()))
                .divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_EVEN)), "RET-" + tx);
        return new Venta(tx, apartado);
    }

    public record Venta(Long transaccionId, Dinero apartado) {}

    public Optional<Integer> porcentajeRetenido(UsuarioId usuarioId) {
        return Optional.ofNullable(retenciones.get(usuarioId.valor())).map(Retencion::porcentaje);
    }

    private Optional<Fila> fila(UsuarioId usuarioId) {
        return jdbc.sql("""
                        select id, saldo, saldo_apartado, saldo_transito, estado from billetera.billetera
                        where usuario_id = :u""")
                .param("u", usuarioId.valor())
                .query((rs, n) -> new Fila(rs.getLong("id"), rs.getBigDecimal("saldo"), rs.getBigDecimal("saldo_apartado"),
                        rs.getBigDecimal("saldo_transito"), rs.getString("estado")))
                .optional();
    }

    private Optional<Long> transaccion(String referencia) {
        return jdbc.sql("select id from billetera.transaccion where referencia = :r").param("r", referencia)
                .query(Long.class).optional();
    }

    private Long registrar(String tipo, BigDecimal monto, String referencia, String descripcion) {
        return jdbc.sql("""
                        insert into billetera.transaccion (tipo, monto, referencia, descripcion)
                        values (:t, :m, :r, :d) returning id""")
                .param("t", tipo).param("m", monto).param("r", referencia)
                .param("d", descripcion == null ? null : descripcion.substring(0, Math.min(150, descripcion.length())))
                .query(Long.class).single();
    }

    private void mover(Long transaccionId, Long billeteraId, BigDecimal monto) {
        var saldo = jdbc.sql("""
                        update billetera.billetera set saldo = saldo + :m, version = version + 1 where id = :id
                        returning saldo""")
                .param("m", monto).param("id", billeteraId).query(BigDecimal.class).single();
        jdbc.sql("""
                        insert into billetera.movimiento (transaccion_id, billetera_id, monto, saldo_posterior)
                        values (:t, :b, :m, :s)""")
                .param("t", transaccionId).param("b", billeteraId).param("m", monto).param("s", saldo).update();
    }

    private BigDecimal saldoMaximo() {
        var hoy = LocalDate.now(clock);
        var uit = parametros.valorVigente("UIT", hoy);
        var factor = parametros.valorVigente("TOPE_SALDO_UIT", hoy);
        if (!(uit instanceof Result.Ok<BigDecimal, ?> u) || !(factor instanceof Result.Ok<BigDecimal, ?> f)) {
            throw new IllegalStateException("Faltan los parámetros del saldo máximo");
        }
        return u.valor().multiply(f.valor());
    }
}
