package com.projects.kapikua_api.asistente.domain.service;

import com.projects.kapikua_api.asistente.domain.model.Borrador;
import com.projects.kapikua_api.asistente.domain.model.DatosCuenta;
import com.projects.kapikua_api.asistente.domain.model.Tarjeta;
import com.projects.kapikua_api.asistente.domain.model.Tarjeta.Dato;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Arma el componente fijo de cada respuesta solo con datos estructurados de los servicios dueños (ADR-22): el texto del
 * modelo nunca pone cifras aquí. Los textos escritos por otras personas (descripciones de movimientos) van como dato.
 */
public final class Tarjetas {
    public static final int MOVIMIENTOS_VISIBLES = 5;
    static final String SIN_DATOS = "No pudimos consultar tus datos en este momento. Puedes verlos en las pantallas de Kapikua.";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private Tarjetas() {}

    public static String soles(BigDecimal monto) {
        var formato = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return "S/ " + formato.format(monto);
    }

    public static String fecha(LocalDate fecha) {
        return FECHA.format(fecha);
    }

    public static Tarjeta sinDatos(String titulo, String enlace, String textoEnlace) {
        return new Tarjeta(titulo, List.of(), enlace, textoEnlace, SIN_DATOS);
    }

    public static Tarjeta saldo(DatosCuenta.Billetera b) {
        var datos = new ArrayList<Dato>();
        datos.add(new Dato("Saldo disponible", soles(b.saldoDisponible())));
        datos.add(new Dato("Saldo en tu billetera", soles(b.saldo())));
        if (b.saldoApartado() != null && b.saldoApartado().signum() > 0) {
            datos.add(new Dato("Apartado para tu crédito", soles(b.saldoApartado())));
        }
        if (b.topePorOperacion() != null) datos.add(new Dato("Máximo por operación", soles(b.topePorOperacion())));
        return new Tarjeta("Tu saldo", datos, "/billetera", "Ir a mi billetera", null);
    }

    public static Tarjeta movimientos(DatosCuenta.Billetera b) {
        var datos = b.movimientos().stream()
                .sorted(Comparator.comparing(DatosCuenta.Movimiento::fecha).reversed())
                .limit(MOVIMIENTOS_VISIBLES)
                .map(m -> new Dato(fecha(m.fecha().toLocalDate()) + " · " + legible(m.tipo())
                        + (m.descripcion() == null || m.descripcion().isBlank() ? "" : " · " + m.descripcion()),
                        soles(m.monto())))
                .toList();
        return new Tarjeta("Tus últimos movimientos", datos, "/billetera", "Ver todos mis movimientos",
                datos.isEmpty() ? "No tienes movimientos en los últimos 30 días." : null);
    }

    public static Tarjeta prestamo(Optional<DatosCuenta.Prestamo> prestamo) {
        if (prestamo.isEmpty()) {
            return new Tarjeta("Tu préstamo", List.of(), "/credito", "Ver créditos", "No tienes un préstamo activo.");
        }
        var p = prestamo.get();
        var datos = new ArrayList<Dato>();
        datos.add(new Dato("Estado", legible(p.estado())));
        datos.add(new Dato("Capital pendiente", soles(p.capitalPendiente())));
        p.proximaPendiente().ifPresent(c -> {
            datos.add(new Dato("Próxima cuota", "N.° " + c.numero() + ", vence el " + fecha(c.vencimiento())));
            datos.add(new Dato("Pendiente de esa cuota", soles(c.pendiente())));
        });
        if (p.cuotasVencidas() > 0) {
            datos.add(new Dato("Cuotas vencidas", Integer.toString(p.cuotasVencidas())));
            datos.add(new Dato("Monto vencido", soles(p.vencido())));
        }
        return new Tarjeta("Tu préstamo", datos, "/credito/prestamo", "Ver mi préstamo", null);
    }

    public static Tarjeta nivel(DatosCuenta.Nivel n) {
        var datos = List.of(
                new Dato("Nivel", n.nivel() + " de " + n.nivelMaximo()),
                new Dato("Cuotas semanales", "de " + n.cuotasMinimas() + " a " + n.maxCuotas()),
                new Dato("TEA", n.tea().stripTrailingZeros().toPlainString() + " %"));
        return new Tarjeta("Tu nivel de crédito", datos, "/nivel", "Ver mi nivel",
                n.bloqueado() ? "Tienes un bloqueo interno por atrasos. Comunícate con atención al cliente." : null);
    }

    /** Pago de cuota: el monto y la fecha salen de créditos; la pantalla de pago calcula y muestra el cobro exacto. */
    public static Tarjeta pagoCuota(DatosCuenta.Cuota cuota, Borrador borrador) {
        var datos = List.of(
                new Dato("Cuota", "N.° " + cuota.numero()),
                new Dato("Vence", fecha(cuota.vencimiento())),
                new Dato("Pendiente", soles(cuota.pendiente())));
        return new Tarjeta("Pago de cuota preparado", datos, borrador.enlace(), "Revisar y pagar",
                "En la pantalla de pago verás el monto exacto y lo confirmas tú.");
    }

    public static Tarjeta transferencia(Borrador borrador, Optional<DatosCuenta.Billetera> billetera) {
        return operacion("Transferencia preparada", borrador, billetera, "Revisar y transferir",
                "Escribe el celular de destino en la pantalla y confirma con tu código.");
    }

    public static Tarjeta retiro(Borrador borrador, Optional<DatosCuenta.Billetera> billetera) {
        return operacion("Retiro preparado", borrador, billetera, "Revisar y retirar",
                "El retiro va a tu cuenta de destino registrada y lo confirmas con tu código.");
    }

    public static Tarjeta recarga(Borrador borrador) {
        return operacion("Recarga preparada", borrador, Optional.empty(), "Revisar y recargar",
                "En la pantalla eliges cómo pagar la recarga.");
    }

    public static Tarjeta simulacion(Borrador borrador, Optional<DatosCuenta.Nivel> nivel) {
        var datos = new ArrayList<Dato>();
        if (borrador.monto() != null) datos.add(new Dato("Monto", soles(borrador.monto())));
        if (borrador.cuotas() != null) datos.add(new Dato("Cuotas semanales", Integer.toString(borrador.cuotas())));
        nivel.ifPresent(n -> datos.add(new Dato("Tu nivel permite", "de " + n.cuotasMinimas() + " a " + n.maxCuotas() + " cuotas")));
        return new Tarjeta("Simulación preparada", datos, borrador.enlace(), "Ver la simulación",
                "Es un cálculo referencial; no es una solicitud de crédito.");
    }

    private static Tarjeta operacion(String titulo, Borrador borrador, Optional<DatosCuenta.Billetera> billetera,
                                     String textoEnlace, String nota) {
        var datos = new ArrayList<Dato>();
        if (borrador.monto() != null) datos.add(new Dato("Monto", soles(borrador.monto())));
        billetera.ifPresent(b -> datos.add(new Dato("Saldo disponible", soles(b.saldoDisponible()))));
        var excede = borrador.monto() != null && billetera.isPresent()
                && borrador.monto().compareTo(billetera.get().saldoDisponible()) > 0;
        var aviso = excede ? "El monto supera tu saldo disponible. " + nota : nota;
        if (borrador.monto() == null) aviso = "Escribe el monto en la pantalla. " + aviso;
        return new Tarjeta(titulo, datos, borrador.enlace(), textoEnlace, aviso);
    }

    /** "PAGO_CUOTA" → "Pago cuota". */
    static String legible(String codigo) {
        if (codigo == null || codigo.isBlank()) return "";
        var texto = codigo.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }
}
