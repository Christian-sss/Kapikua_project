package com.projects.kapikua_api.identidad.infrastructure.adapter.out.externo;

import com.projects.kapikua_api.identidad.application.port.in.CaptchaGenerado;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;

import static org.assertj.core.api.Assertions.assertThat;

class CaptchaImagenAdapterTest {
    @Test
    void laImagenEsUnPngQueNoRevelaElNumeroComoTexto() throws Exception {
        var numero = "80417";
        var bytes = new CaptchaImagenAdapter().png(numero);
        var imagen = ImageIO.read(new ByteArrayInputStream(bytes));

        assertThat(imagen.getWidth()).isEqualTo(190);
        assertThat(imagen.getHeight()).isEqualTo(64);
        var colores = new HashSet<Integer>();
        for (int y = 0; y < imagen.getHeight(); y++) {
            for (int x = 0; x < imagen.getWidth(); x++) colores.add(imagen.getRGB(x, y));
        }
        assertThat(colores).as("fondo, dígitos y ruido").hasSizeGreaterThan(2);
        assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain(numero);
        var reto = new CaptchaGenerado("reto", Base64.getEncoder().encodeToString(bytes));
        assertThat(reto.toString()).doesNotContain(numero);
    }
}
