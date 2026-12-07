package com.projects.kapikua_api.shared.cliente;

import com.projects.kapikua_api.shared.Result;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * Cliente REST para las llamadas {@code /internal/**} entre servicios: URL base, cabecera {@code X-Internal-Token} y
 * tiempo de espera (3 s por defecto). Nunca lanza por fallas del otro servicio: devuelve {@link Result}.
 */
public class ClienteInterno {
    public static final String CABECERA_TOKEN = "X-Internal-Token";
    public static final Duration ESPERA_POR_DEFECTO = Duration.ofSeconds(3);

    private final RestClient cliente;

    public ClienteInterno(String urlBase, String tokenInterno) {
        this(urlBase, tokenInterno, ESPERA_POR_DEFECTO);
    }

    public ClienteInterno(String urlBase, String tokenInterno, Duration espera) {
        this(RestClient.builder().requestFactory(fabrica(espera)), urlBase, tokenInterno);
    }

    /** Usa la fábrica de peticiones que ya trae el builder (así las pruebas pueden enlazar un servidor simulado). */
    public ClienteInterno(RestClient.Builder builder, String urlBase, String tokenInterno) {
        this.cliente = builder
                .baseUrl(urlBase)
                .defaultHeader(CABECERA_TOKEN, tokenInterno)
                .build();
    }

    private static JdkClientHttpRequestFactory fabrica(Duration espera) {
        var fabrica = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(espera).build());
        fabrica.setReadTimeout(espera);
        return fabrica;
    }

    public <T> Result<T, ErrorInterno> get(String uri, Class<T> tipo, Object... variables) {
        return ejecutar(() -> cliente.get().uri(uri, variables).retrieve().body(tipo));
    }

    public <T> Result<T, ErrorInterno> get(String uri, ParameterizedTypeReference<T> tipo, Object... variables) {
        return ejecutar(() -> cliente.get().uri(uri, variables).retrieve().body(tipo));
    }

    public <T> Result<T, ErrorInterno> post(String uri, Object cuerpo, Class<T> tipo, Object... variables) {
        return ejecutar(() -> {
            var peticion = cliente.post().uri(uri, variables);
            if (cuerpo != null) peticion.body(cuerpo);
            return peticion.retrieve().body(tipo);
        });
    }

    private static <T> Result<T, ErrorInterno> ejecutar(Supplier<T> llamada) {
        try {
            return Result.ok(llamada.get());
        } catch (RestClientResponseException e) {
            var tipo = e.getStatusCode().is4xxClientError()
                    ? ErrorInterno.Tipo.RECHAZADO : ErrorInterno.Tipo.NO_DISPONIBLE;
            return Result.err(new ErrorInterno(tipo, e.getStatusCode().value(), e.getResponseBodyAsString()));
        } catch (RuntimeException e) {
            return Result.err(new ErrorInterno(ErrorInterno.Tipo.NO_DISPONIBLE, 0, e.getMessage()));
        }
    }
}
