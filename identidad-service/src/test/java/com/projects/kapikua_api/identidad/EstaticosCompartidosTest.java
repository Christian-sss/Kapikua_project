package com.projects.kapikua_api.identidad;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fase 8: al retirar el monolito, los archivos estáticos que usan las páginas de todos los servicios (css, js e
 * imágenes) los sirve identidad-service, a donde el gateway envía las rutas por defecto.
 */
class EstaticosCompartidosTest {
    @Test
    void estaticosCompartidosEstanEnElServicioDeIdentidad() {
        for (var ruta : new String[]{"static/css/app.css", "static/css/tokens.css", "static/js/app.js",
                "static/js/credito-en-vivo.js", "static/js/billetera-en-vivo.js", "static/css/img/logo-kapikua.png"}) {
            assertThat(new ClassPathResource(ruta).exists()).as(ruta).isTrue();
        }
    }
}
