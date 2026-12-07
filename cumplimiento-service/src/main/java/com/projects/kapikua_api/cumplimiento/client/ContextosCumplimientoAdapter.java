package com.projects.kapikua_api.cumplimiento.client;

import com.projects.kapikua_api.cumplimiento.model.OperacionObservada;
import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.cliente.ErrorInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Lo que Cumplimiento pide a Billetera e Identidad, por REST interno. Mientras esos contextos sigan en el monolito,
 * las rutas {@code /internal/**} las expone él. Una falla de red o un 5xx sube como excepción: quien llama (el oyente de
 * eventos o la página del Administrador) la registra o la muestra, como pasaba antes con una falla de base de datos.
 */
@Component
class ContextosCumplimientoAdapter implements ContextosCumplimiento {
    private static final ParameterizedTypeReference<List<OperacionObservada>> OPERACIONES = new ParameterizedTypeReference<>() {};
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    record TitularDto(Long usuarioId) {}

    record EstadoDto(boolean bloqueada) {}

    private final ClienteInterno monolito;
    private final ClienteIdentidad identidad;

    ContextosCumplimientoAdapter(@Qualifier("monolito") ClienteInterno monolito, ClienteIdentidad identidad) {
        this.monolito = monolito;
        this.identidad = identidad;
    }

    @Override
    public List<OperacionObservada> operaciones(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta) {
        return requerir(monolito.get("/internal/billeteras/{id}/operaciones?desde={desde}&hasta={hasta}", OPERACIONES,
                billeteraId, desde.format(ISO), hasta.format(ISO)));
    }

    @Override
    public Optional<UsuarioId> titular(Long billeteraId) {
        return opcional(monolito.get("/internal/billeteras/{id}/titular", TitularDto.class, billeteraId))
                .map(t -> new UsuarioId(t.usuarioId()));
    }

    @Override
    public boolean billeteraBloqueada(Long billeteraId) {
        return requerir(monolito.get("/internal/billeteras/{id}/estado", EstadoDto.class, billeteraId)).bloqueada();
    }

    @Override
    public Optional<String> bloquear(Long billeteraId, String motivo) {
        return switch (monolito.post("/internal/billeteras/{id}/bloquear", Map.of("motivo", motivo), Void.class, billeteraId)) {
            case Result.Ok<Void, ErrorInterno> ok -> Optional.empty();
            case Result.Err<Void, ErrorInterno> err -> Optional.of(err.error().tipo() == ErrorInterno.Tipo.RECHAZADO
                    ? err.error().detalle() : err.error().mensaje());
        };
    }

    @Override
    public boolean operacionDelUsuario(UsuarioId usuarioId, Long transaccionId) {
        return switch (monolito.get("/internal/usuarios/{usuario}/transacciones/{transaccion}", Void.class,
                usuarioId.valor(), transaccionId)) {
            case Result.Ok<Void, ErrorInterno> ok -> true;
            case Result.Err<Void, ErrorInterno> err -> {
                if (noExiste(err.error())) yield false;
                throw falla(err.error());
            }
        };
    }

    @Override
    public RecargasYRetiros recargasYRetiros(Long billeteraId, OffsetDateTime desde, OffsetDateTime hasta) {
        return requerir(monolito.get("/internal/billeteras/{id}/recargas-retiros?desde={desde}&hasta={hasta}",
                RecargasYRetiros.class, billeteraId, desde.format(ISO), hasta.format(ISO)));
    }

    @Override
    public Optional<DatosCliente> cliente(UsuarioId usuarioId) {
        return identidad.porId(usuarioId).map(u -> new DatosCliente(u.nombres() + " " + u.apellidos(), u.dniEnmascarado()));
    }

    private static <T> T requerir(Result<T, ErrorInterno> resultado) {
        return switch (resultado) {
            case Result.Ok<T, ErrorInterno> ok -> ok.valor();
            case Result.Err<T, ErrorInterno> err -> throw falla(err.error());
        };
    }

    /** 404 = no existe (como un Optional vacío); cualquier otra falla sube. */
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
        return new IllegalStateException("Falló la llamada interna (" + error.tipo() + ", " + error.estado() + "): "
                + error.detalle());
    }
}
