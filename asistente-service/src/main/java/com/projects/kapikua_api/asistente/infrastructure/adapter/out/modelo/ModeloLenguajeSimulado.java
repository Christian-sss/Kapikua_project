package com.projects.kapikua_api.asistente.infrastructure.adapter.out.modelo;

import com.projects.kapikua_api.asistente.application.port.out.ModeloLenguaje;
import com.projects.kapikua_api.asistente.domain.error.ErrorAsistente;
import com.projects.kapikua_api.asistente.domain.model.Accion;
import com.projects.kapikua_api.asistente.domain.model.Interpretacion;
import com.projects.kapikua_api.asistente.domain.model.Mensaje;
import com.projects.kapikua_api.shared.Result;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * El modelo de las pruebas y del desarrollo sin red, como los demás simuladores del sistema (ADR-22, criterio 11):
 * reconoce la acción por palabras clave en el último mensaje del cliente, sin salir a ninguna red. El adaptador de
 * Ollama llega en la fase 4 y se elige con {@code kapikua.ia.proveedor}.
 */
@Component
@ConditionalOnProperty(name = "kapikua.ia.proveedor", havingValue = "simulado", matchIfMissing = true)
class ModeloLenguajeSimulado implements ModeloLenguaje {
    private static final Pattern MILES = Pattern.compile("(\\d),(\\d{3})(?!\\d)");
    private static final Pattern CUOTAS = Pattern.compile("(\\d{1,2})\\s*(cuotas|semanas)");
    private static final Pattern NUMERO = Pattern.compile("(?<![\\d.,])(\\d+(?:[.,]\\d{1,2})?)(?![\\d])(?!\\s*(cuotas|semanas|meses|dias))");

    @Override
    public Result<Interpretacion, ErrorAsistente> interpretar(List<Mensaje> historial, Duration espera) {
        var ultimo = historial.reversed().stream().filter(Mensaje::esDelCliente).findFirst();
        if (ultimo.isEmpty()) return Result.ok(Interpretacion.de(Accion.CONVERSAR));
        var texto = normalizar(ultimo.get().texto());
        var accion = accion(texto);
        return Result.ok(new Interpretacion(accion, monto(texto), cuotas(texto), null));
    }

    static Accion accion(String t) {
        if (tiene(t, "pag") && tiene(t, "cuota", "prestamo", "credito", "deuda")) return Accion.PAGAR_CUOTA;
        if (tiene(t, "simul", "necesito un prestamo", "quiero un prestamo", "pedir un prestamo", "solicitar un prestamo",
                "sacar un prestamo", "necesito un credito", "quiero un credito", "pedir un credito", "solicitar un credito",
                "me prestan", "me pueden prestar", "prestame")) return Accion.SIMULAR_CREDITO;
        if (tiene(t, "transfer", "transfi", "envia", "enviar", "envie", "mandar", "mandale", "yapea", "pasale")) return Accion.TRANSFERIR;
        if (tiene(t, "retir", "sacar plata", "sacar dinero", "sacar mi", "a mi cuenta del banco", "a mi banco")) return Accion.RETIRAR;
        if (tiene(t, "recarg", "cargar saldo", "agregar saldo", "anadir saldo", "meter plata", "poner plata")) return Accion.RECARGAR;
        if (tiene(t, "movimiento", "historial", "ultimas operaciones", "ultimos pagos", "en que gaste", "cobros", "que me pagaron"))
            return Accion.VER_MOVIMIENTOS;
        if (tiene(t, "saldo", "cuanto tengo", "cuanta plata", "cuanto dinero", "billetera")) return Accion.CONSULTAR_SALDO;
        if (tiene(t, "nivel", "subir de")) return Accion.CONSULTAR_NIVEL;
        if (tiene(t, "cuota", "prestamo", "credito", "debo", "deuda", "vence", "cronograma")) return Accion.CONSULTAR_PRESTAMO;
        return Accion.CONVERSAR;
    }

    /** El primer número que no son cuotas, ni un celular, ni el número de otro usuario. */
    static BigDecimal monto(String t) {
        var sinMiles = MILES.matcher(t).replaceAll("$1$2");
        var m = NUMERO.matcher(sinMiles);
        while (m.find()) {
            var antes = sinMiles.substring(Math.max(0, m.start() - 9), m.start());
            var valor = m.group(1).replace(',', '.');
            if (antes.contains("usuario") || antes.contains("cuenta") || valor.matches("9\\d{8}")) continue;
            return new BigDecimal(valor);
        }
        return null;
    }

    static Integer cuotas(String t) {
        var m = CUOTAS.matcher(t);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    static String normalizar(String texto) {
        var sinTildes = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinTildes.toLowerCase(Locale.ROOT).replaceAll("s/\\.?", " ").replaceAll("\\s+", " ").strip();
    }

    private static boolean tiene(String texto, String... claves) {
        for (var c : claves) if (texto.contains(c)) return true;
        return false;
    }
}
