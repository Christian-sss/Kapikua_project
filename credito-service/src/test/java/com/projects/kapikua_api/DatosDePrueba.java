package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

public final class DatosDePrueba {
    public record Cliente(UsuarioId id, String dni, String celular) {}

    private final UsuariosDePrueba usuarios;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public DatosDePrueba(UsuariosDePrueba usuarios, JdbcTemplate jdbc, Clock clock) {
        this.usuarios = usuarios;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public Cliente cliente(char digito) {
        var r = ThreadLocalRandom.current();
        String dni;
        do { dni = String.valueOf(1_000_000 + r.nextInt(8_999_999)) + digito; }
        while (dni.endsWith("666") || existe("select count(*) from identidad.usuario where dni = ?", dni));
        var celular = celularLibre();
        var id = usuarios.registrar(dni, "p" + dni + "@outlook.com", celular, "Negocio " + dni);
        return new Cliente(id, dni, celular);
    }

    /*
     * La base de prueba se reutiliza entre corridas, así que un valor al azar puede repetir uno que ya existe y romper
     * una restricción UNIQUE. Por eso el celular y el DNI descartan los ya usados, y los pagadores ficticios toman ids
     * correlativos en un rango propio (desde 5 000 000), lejos de los que genera identidad.
     */
    private static final long PRIMER_PAGADOR = 5_000_000L;

    private String celularLibre() {
        var r = ThreadLocalRandom.current();
        String celular;
        do { celular = "9" + (10_000_000 + r.nextInt(89_999_999)); }
        while (existe("select count(*) from billetera.billetera where numero_celular = ?", celular));
        return celular;
    }

    private long siguientePagador() {
        return jdbc.queryForObject("select coalesce(max(usuario_id), ?) + 1 from billetera.billetera where usuario_id >= ?",
                Long.class, PRIMER_PAGADOR - 1, PRIMER_PAGADOR);
    }

    private boolean existe(String sql, String valor) {
        return jdbc.queryForObject(sql, Integer.class, valor) > 0;
    }

    public void conHistoriaDeCobros(UsuarioId cliente) {
        var billetera = jdbc.queryForObject("select id from billetera.billetera where usuario_id = ?", Long.class, cliente.valor());
        jdbc.update("update billetera.billetera set fecha_apertura = now() - interval '200 days' where id = ?", billetera);
        var pagadores = new ArrayList<Long>();
        for (int i = 0; i < 15; i++) {
            pagadores.add(jdbc.queryForObject("""
                    insert into billetera.billetera (usuario_id, numero_celular, saldo, fecha_apertura)
                    values (?, ?, 5000, now() - interval '300 days') returning id""", Long.class,
                    siguientePagador(), celularLibre()));
        }
        var lunesActual = LocalDate.now(clock).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (int semana = 1; semana <= 12; semana++) {
            for (int k = 0; k < 5; k++) {
                var fecha = Timestamp.from(lunesActual.minusWeeks(semana).plusDays(k)
                        .atTime(10, 0).atZone(clock.getZone()).toInstant());
                var tx = jdbc.queryForObject("""
                        insert into billetera.transaccion (tipo, monto, referencia, fecha)
                        values ('PAGO_NEGOCIO', 300, ?, ?) returning id""", Long.class, UUID.randomUUID().toString(), fecha);
                jdbc.update("insert into billetera.movimiento (transaccion_id, billetera_id, monto, saldo_posterior, fecha) values (?, ?, -300, 1000, ?)",
                        tx, pagadores.get(((semana - 1) * 5 + k) % 15), fecha);
                jdbc.update("insert into billetera.movimiento (transaccion_id, billetera_id, monto, saldo_posterior, fecha) values (?, ?, 300, 1000, ?)",
                        tx, billetera, fecha);
            }
        }
    }

    /** Saldo inicial de prueba: el sistema no tiene recarga, así que se carga directo en la base. */
    public void fondear(UsuarioId cliente, String monto) {
        assertThat(jdbc.update("update billetera.billetera set saldo = saldo + ? where usuario_id = ?",
                new java.math.BigDecimal(monto), cliente.valor())).isEqualTo(1);
    }

    public java.math.BigDecimal saldo(UsuarioId u) {
        return jdbc.queryForObject("select saldo from billetera.billetera where usuario_id = ?", java.math.BigDecimal.class, u.valor());
    }
}
