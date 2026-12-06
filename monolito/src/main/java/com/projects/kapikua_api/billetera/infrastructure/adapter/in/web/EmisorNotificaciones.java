package com.projects.kapikua_api.billetera.infrastructure.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.util.Map;

/**
 * Lo que hacen los proveedores reales: firman el cuerpo con su secreto y lo envían por HTTP a
 * /notificaciones/{proveedor}. Lo usan los simuladores de demostración.
 */
@Component
class EmisorNotificaciones {
    record Envio(int estado, String respuesta) {
        boolean aceptado() {
            return estado == 200;
        }
    }

    private final FirmaNotificaciones firma;
    private final ObjectMapper json;
    private final Clock clock;
    private final RestClient http = RestClient.create();

    EmisorNotificaciones(FirmaNotificaciones firma, ObjectMapper json, Clock clock) {
        this.firma = firma;
        this.json = json;
        this.clock = clock;
    }

    Envio enviar(HttpServletRequest request, String proveedor, Map<String, ?> datos) {
        var cuerpo = json.writeValueAsString(datos);
        var sello = clock.instant().getEpochSecond();
        var url = ServletUriComponentsBuilder.fromContextPath(request).path("/notificaciones/" + proveedor).toUriString();
        try {
            var respuesta = http.post().uri(url).contentType(MediaType.APPLICATION_JSON)
                    .header("X-Timestamp", String.valueOf(sello))
                    .header("X-Firma", firma.firmar(proveedor, sello, cuerpo).orElse(""))
                    .body(cuerpo).retrieve().body(String.class);
            return new Envio(200, respuesta);
        } catch (RestClientResponseException e) {
            return new Envio(e.getStatusCode().value(), e.getResponseBodyAsString());
        }
    }
}
