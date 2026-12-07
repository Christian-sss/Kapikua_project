package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Registra un cliente como lo deja identidad-service (usuario con sus términos aceptados) y su billetera ACTIVA como la
 * abre billetera-service al recibir {@code UsuarioRegistrado} (en la tabla que deja el script base en la base de prueba).
 */
@Component
public class UsuariosDePrueba {
    private final JdbcClient jdbc;

    UsuariosDePrueba(JdbcClient jdbc) {
        this.jdbc = jdbc;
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
        jdbc.sql("insert into billetera.billetera (usuario_id, numero_celular, nombre_negocio) values (:u, :c, :n)")
                .param("u", id).param("c", celular).param("n", negocio).update();
        return new UsuarioId(id);
    }
}
