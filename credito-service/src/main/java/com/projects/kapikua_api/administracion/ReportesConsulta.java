package com.projects.kapikua_api.administracion;

import com.projects.kapikua_api.shared.infrastructure.HoraLocal;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.projects.kapikua_api.shared.identidad.ResumenUsuario;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Datos de los reportes de créditos y cobranza para cumplimiento-service. Los de clientes, transacciones y
 * conciliación salieron con billetera a billetera-service (fase 6).
 */
@Repository
public class ReportesConsulta {
    public static final int MAX_FILAS = 300;
    public static final int MAX_FILAS_DESCARGA = 10_000;

    public record Indicador(String etiqueta, String valor) {}

    public record Reporte<T>(List<T> filas, boolean truncado, List<Indicador> indicadores, List<Grafico> graficos) {
        public boolean vacio() { return filas.isEmpty(); }
    }

    public record FilaCredito(Long id, String codigo, String dni, String nombre, Dinero monto, BigDecimal tea, int cuotas,
                              String estado, OffsetDateTime desembolso, Dinero porCobrar) {}

    public record FilaCuota(Long prestamoId, String dni, int numero, LocalDate vencimiento, Dinero total, Dinero pagado,
                            Dinero moratorio, String estado, LocalDate fechaPago, long diasAtraso) {}

    private final JdbcClient jdbc;
    private final Clock clock;
    private final ClienteIdentidad identidad;

    public ReportesConsulta(JdbcClient jdbc, Clock clock, ClienteIdentidad identidad) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.identidad = identidad;
    }

    public Reporte<FilaCredito> creditos(Periodo p, String estado) {
        return creditos(p, estado, MAX_FILAS);
    }

    public Reporte<FilaCredito> creditos(Periodo p, String estado, int limite) {
        var filtro = """
                from credito.prestamo p
                where p.fecha_desembolso >= :desde and p.fecha_desembolso < :hasta
                  and (cast(:estado as varchar) is null or p.estado = :estado)""";
        var filasCredito = parametros(jdbc.sql("""
                select p.id, p.codigo_credito_efa, p.usuario_id, p.monto, p.tea,
                       p.estado, p.fecha_desembolso,
                       (select count(*) from credito.cuota c where c.prestamo_id = p.id and c.estado <> 'ANULADA') as cuotas,
                       (select coalesce(sum(c.capital + c.interes + c.interes_moratorio - c.monto_pagado), 0)
                        from credito.cuota c where c.prestamo_id = p.id and c.estado in ('PENDIENTE', 'VENCIDA')) as por_cobrar
                %s order by p.fecha_desembolso desc limit %d""".formatted(filtro, limite + 1)), p, estado)
                .query((rs, n) -> new FilaCredito(rs.getLong("id"), rs.getString("codigo_credito_efa"),
                        rs.getLong("usuario_id") + "", "", dinero(rs.getBigDecimal("monto")), rs.getBigDecimal("tea"), rs.getInt("cuotas"),
                        rs.getString("estado"), HoraLocal.leer(rs, "fecha_desembolso"),
                        dinero(rs.getBigDecimal("por_cobrar"))))
                .list();
        // Nombre y DNI (enmascarado) del deudor los entrega identidad-service.
        var deudores = resumenes(filasCredito.stream().map(f -> Long.valueOf(f.dni())).toList());
        var filas = filasCredito.stream().map(f -> {
            var u = deudores.get(Long.valueOf(f.dni()));
            return new FilaCredito(f.id(), f.codigo(), u == null ? "—" : u.dniEnmascarado(), u == null ? "—" : u.nombre(),
                    f.monto(), f.tea(), f.cuotas(), f.estado(), f.desembolso(), f.porCobrar());
        }).toList();

        var totales = parametros(jdbc.sql("""
                select count(*) as n, coalesce(sum(p.monto), 0) as desembolsado,
                       count(*) filter (where p.estado = 'EN_MORA') as en_mora\s""" + filtro), p, estado).query().singleRow();
        var solicitudes = jdbc.sql("""
                select o.estado as etiqueta, count(*) as valor from credito.oferta o
                where o.fecha >= :desde and o.fecha < :hasta group by 1 order by 2 desc""")
                .param("desde", p.inicio(clock.getZone())).param("hasta", p.fin(clock.getZone()));
        var indicadores = List.of(
                new Indicador("Préstamos desembolsados", totales.get("n").toString()),
                new Indicador("Monto desembolsado", dinero((BigDecimal) totales.get("desembolsado")).toString()),
                new Indicador("En mora", totales.get("en_mora").toString()));
        var graficos = List.of(
                Grafico.de("Préstamos por estado", mapa(parametros(jdbc.sql(
                        "select p.estado as etiqueta, count(*) as valor " + filtro + " group by 1 order by 2 desc"), p, estado)), cantidad()),
                Grafico.de("Solicitudes del período por estado", mapa(solicitudes), cantidad()));
        return reporte(filas, limite, indicadores, graficos);
    }

    public Reporte<FilaCuota> cobranza(Periodo p, String estado) {
        return cobranza(p, estado, MAX_FILAS);
    }

    public Reporte<FilaCuota> cobranza(Periodo p, String estado, int limite) {
        var filtro = """
                from credito.cuota c join credito.prestamo p on p.id = c.prestamo_id
                where c.fecha_vencimiento >= :dia_desde and c.fecha_vencimiento < :dia_hasta and c.estado <> 'ANULADA'
                  and (cast(:estado as varchar) is null or c.estado = :estado)""";
        var hoy = LocalDate.now(clock);
        var cuotasCrudas = cuotas(jdbc.sql("""
                select p.id as prestamo, p.usuario_id, c.numero, c.fecha_vencimiento,
                       c.capital + c.interes + c.interes_moratorio as total, c.monto_pagado, c.interes_moratorio, c.estado, c.fecha_pago
                %s order by c.fecha_vencimiento, p.id, c.numero limit %d""".formatted(filtro, limite + 1)), p, estado)
                .query((rs, n) -> {
                    var venc = rs.getObject("fecha_vencimiento", LocalDate.class);
                    var pago = rs.getObject("fecha_pago", LocalDate.class);
                    var est = rs.getString("estado");
                    var hasta = pago != null ? pago : est.equals("VENCIDA") ? hoy : venc;
                    return new FilaCuota(rs.getLong("prestamo"), rs.getLong("usuario_id") + "", rs.getInt("numero"), venc,
                            dinero(rs.getBigDecimal("total")), dinero(rs.getBigDecimal("monto_pagado")),
                            dinero(rs.getBigDecimal("interes_moratorio")), est, pago,
                            Math.max(0, ChronoUnit.DAYS.between(venc, hasta)));
                })
                .list();
        var titulares = resumenes(cuotasCrudas.stream().map(c -> Long.valueOf(c.dni())).toList());
        var filas = cuotasCrudas.stream().map(c -> {
            var u = titulares.get(Long.valueOf(c.dni()));
            return new FilaCuota(c.prestamoId(), u == null ? "—" : u.dniEnmascarado(), c.numero(), c.vencimiento(),
                    c.total(), c.pagado(), c.moratorio(), c.estado(), c.fechaPago(), c.diasAtraso());
        }).toList();

        var totales = cuotas(jdbc.sql("""
                select count(*) as n, coalesce(sum(c.capital + c.interes + c.interes_moratorio), 0) as esperado,
                       coalesce(sum(c.monto_pagado), 0) as cobrado, coalesce(sum(c.interes_moratorio), 0) as moratorio,
                       count(*) filter (where c.estado = 'PAGADA' and c.fecha_pago <= c.fecha_vencimiento) as a_tiempo,
                       count(*) filter (where c.fecha_vencimiento < :hoy) as vencibles\s""" + filtro), p, estado)
                .param("hoy", hoy).query().singleRow();
        long vencibles = ((Number) totales.get("vencibles")).longValue();
        long aTiempo = ((Number) totales.get("a_tiempo")).longValue();
        var pagosPorOrigen = jdbc.sql("""
                select case when origen = 'AVAL' then 'Pagado por el aval'
                            when automatico then 'Cobro automático' else 'Pago manual' end as etiqueta,
                       sum(monto) as valor
                from credito.pago where fecha >= :desde and fecha < :hasta group by 1 order by 2 desc""")
                .param("desde", p.inicio(clock.getZone())).param("hasta", p.fin(clock.getZone()));
        var retenido = jdbc.sql("select coalesce(sum(monto), 0) from credito.retencion where fecha >= :desde and fecha < :hasta")
                .param("desde", p.inicio(clock.getZone())).param("hasta", p.fin(clock.getZone())).query(BigDecimal.class).single();
        var indicadores = List.of(
                new Indicador("Cuotas del período", totales.get("n").toString()),
                new Indicador("Monto esperado", dinero((BigDecimal) totales.get("esperado")).toString()),
                new Indicador("Monto cobrado", dinero((BigDecimal) totales.get("cobrado")).toString()),
                new Indicador("Interés moratorio", dinero((BigDecimal) totales.get("moratorio")).toString()),
                new Indicador("Pagadas a tiempo", vencibles == 0 ? "—" : (aTiempo * 100 / vencibles) + " % de las ya vencidas"),
                new Indicador("Retenido de ventas", dinero(retenido).toString()));
        var graficos = List.of(
                Grafico.de("Cuotas por estado", mapa(cuotas(jdbc.sql(
                        "select c.estado as etiqueta, count(*) as valor " + filtro + " group by 1 order by 2 desc"), p, estado)), cantidad()),
                Grafico.de("Pagos del período por origen", mapa(pagosPorOrigen), montos()));
        return reporte(filas, limite, indicadores, graficos);
    }

    /** Una recarga o un retiro del período, tal como lo guarda billetera (sin el resultado de la conciliación). */
    private JdbcClient.StatementSpec parametros(JdbcClient.StatementSpec sql, Periodo p, String estado) {
        return sql.param("desde", p.inicio(clock.getZone())).param("hasta", p.fin(clock.getZone())).param("estado", estado);
    }

    private JdbcClient.StatementSpec cuotas(JdbcClient.StatementSpec sql, Periodo p, String estado) {
        return sql.param("dia_desde", p.desde()).param("dia_hasta", p.hasta()).param("estado", estado);
    }

    private static Map<String, BigDecimal> mapa(JdbcClient.StatementSpec sql) {
        var datos = new LinkedHashMap<String, BigDecimal>();
        sql.query((rs, n) -> datos.put(rs.getString("etiqueta"), rs.getBigDecimal("valor"))).list();
        return datos;
    }

    private static <T> Reporte<T> reporte(List<T> filas, int limite, List<Indicador> indicadores, List<Grafico> graficos) {
        var truncado = filas.size() > limite;
        return new Reporte<>(truncado ? filas.subList(0, limite) : filas, truncado, indicadores, graficos);
    }

    private Map<Long, ResumenUsuario> resumenes(Collection<Long> ids) {
        return identidad.resumenes(ids.stream().filter(java.util.Objects::nonNull).toList()).stream()
                .collect(Collectors.toMap(ResumenUsuario::id, u -> u));
    }

    private static Dinero dinero(BigDecimal valor) {
        return valor == null ? Dinero.CERO : Dinero.de(valor);
    }

    private static Function<BigDecimal, String> cantidad() {
        return v -> v.stripTrailingZeros().toPlainString();
    }

    private static Function<BigDecimal, String> montos() {
        return v -> Dinero.de(v).toString();
    }
}
