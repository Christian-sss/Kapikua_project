package com.projects.kapikua_api;

import com.projects.kapikua_api.billetera.application.port.in.AbrirBilleteraUseCase;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Registra un cliente como lo deja identidad-service (usuario con sus términos aceptados) y abre su billetera como lo
 * haría el consumidor de {@code UsuarioRegistrado}.
 */
@Component
public class UsuariosDePrueba {
    private final JdbcClient jdbc;
    private final AbrirBilleteraUseCase abrirBilletera;

    UsuariosDePrueba(JdbcClient jdbc, AbrirBilleteraUseCase abrirBilletera) {
        this.jdbc = jdbc;
        this.abrirBilletera = abrirBilletera;
    }

    public UsuarioId registrar(String dni, String correo, String celular, String negocio) {
        var id = jdbc.sql("""
                        insert into identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento,
                                                       identidad_validada, fecha_validacion)
                        values (:dni, :correo, 'sin-clave', 'Cliente', :apellidos, date '1990-01-01', true, now())
                        returning id""")
                .param("dni", dni).param("correo", correo).param("apellidos", "Prueba " + dni.substring(4))
                .query(Long.class).single();
        jdbc.sql("insert into identidad.consentimiento (usuario_id, tipo, version_texto) values (:u, 'TERMINOS_SERVICIO', 'v1')")
                .param("u", id).update();
        var usuarioId = new UsuarioId(id);
        if (abrirBilletera.abrir(usuarioId, celular, negocio) instanceof Result.Err<Long, ?> err) {
            throw new IllegalStateException("No se pudo abrir la billetera: " + err.error());
        }
        return usuarioId;
    }
}
