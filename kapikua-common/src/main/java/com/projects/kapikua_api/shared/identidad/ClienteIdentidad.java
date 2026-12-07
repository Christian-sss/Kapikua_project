package com.projects.kapikua_api.shared.identidad;

import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import org.springframework.core.ParameterizedTypeReference;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Lo que los demás servicios piden a identidad-service por REST interno: datos del usuario
 * ({@code GET /internal/usuarios/{id}}), consentimientos ({@code /internal/consentimientos/{usuarioId}}) y garantía del
 * aval ({@code GET /internal/garantias-aval/{usuarioId}}). Reemplaza a {@code IdentidadService} y
 * {@code ConsentimientoService}. Un 404 es "no existe"; cualquier otra falla sube como excepción, como antes subía una
 * falla de base de datos.
 */
public class ClienteIdentidad {
    private static final ParameterizedTypeReference<List<ResumenUsuario>> RESUMENES = new ParameterizedTypeReference<>() {};

    record Vigentes(Set<TipoConsentimiento> vigentes) {}

    record Garantia(boolean vigente) {}

    private final ClienteInterno cliente;

    public ClienteIdentidad(ClienteInterno cliente) {
        this.cliente = cliente;
    }

    public Optional<DatosIdentidad> porId(UsuarioId usuarioId) {
        return opcional(cliente.get("/internal/usuarios/{id}", DatosIdentidad.class, usuarioId.valor()));
    }

    /** "Ana P.": primer nombre e inicial del primer apellido; "Usuario Kapikua" si el usuario no existe. */
    public String nombreEnmascarado(UsuarioId usuarioId) {
        return porId(usuarioId).map(u -> {
            var primerNombre = u.nombres().trim().split("\\s+")[0];
            var inicial = u.apellidos().isBlank() ? "" : Character.toUpperCase(u.apellidos().trim().charAt(0)) + ".";
            return primerNombre + " " + inicial;
        }).orElse("Usuario Kapikua");
    }

    public boolean consentimientoVigente(UsuarioId usuarioId, TipoConsentimiento tipo) {
        return opcional(cliente.get("/internal/consentimientos/{usuarioId}", Vigentes.class, usuarioId.valor()))
                .map(v -> v.vigentes().contains(tipo)).orElse(false);
    }

    /** Registra el consentimiento con la versión de textos vigente en identidad. {@code false}: el usuario no existe. */
    public boolean otorgarConsentimiento(UsuarioId usuarioId, TipoConsentimiento tipo) {
        return switch (cliente.post("/internal/consentimientos/{usuarioId}", Map.of("tipo", tipo), Void.class,
                usuarioId.valor())) {
            case Result.Ok<Void, ErrorInterno> ok -> true;
            case Result.Err<Void, ErrorInterno> err -> {
                if (noExiste(err.error())) yield false;
                throw falla(err.error());
            }
        };
    }

    /** El aval tiene vigente su consentimiento de garantía (incluye su autorización de retención, RN-39). */
    public boolean garantiaAvalVigente(UsuarioId usuarioId) {
        return opcional(cliente.get("/internal/garantias-aval/{usuarioId}", Garantia.class, usuarioId.valor()))
                .map(Garantia::vigente).orElse(false);
    }

    /** Usuarios por id (para los reportes); los que no existen no aparecen. */
    public List<ResumenUsuario> resumenes(Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        var lista = ids.stream().distinct().map(String::valueOf).collect(Collectors.joining(","));
        return requerir(cliente.get("/internal/usuarios?ids={ids}", RESUMENES, lista));
    }

    /** Clientes registrados en el período (para el reporte de clientes). */
    public List<ResumenUsuario> clientesRegistrados(OffsetDateTime desde, OffsetDateTime hasta) {
        return requerir(cliente.get("/internal/reportes/clientes?desde={desde}&hasta={hasta}", RESUMENES,
                desde.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), hasta.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)));
    }

    private static <T> T requerir(Result<T, ErrorInterno> resultado) {
        return switch (resultado) {
            case Result.Ok<T, ErrorInterno> ok -> ok.valor();
            case Result.Err<T, ErrorInterno> err -> throw falla(err.error());
        };
    }

    private static <T> Optional<T> opcional(Result<T, ErrorInterno> resultado) {
        return switch (resultado) {
            case Result.Ok<T, ErrorInterno> ok -> Optional.ofNullable(ok.valor());
            case Result.Err<T, ErrorInterno> err -> {
                if (noExiste(err.error())) yield Optional.empty();
                throw falla(err.error());
            }
        };
    }

    private static boolean noExiste(ErrorInterno error) {
        return error.tipo() == ErrorInterno.Tipo.RECHAZADO && error.estado() == 404;
    }

    private static IllegalStateException falla(ErrorInterno error) {
        return new IllegalStateException("Falló la llamada a identidad (" + error.tipo() + ", " + error.estado() + "): "
                + error.detalle());
    }
}
