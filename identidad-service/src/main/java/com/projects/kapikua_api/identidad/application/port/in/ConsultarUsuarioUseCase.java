package com.projects.kapikua_api.identidad.application.port.in;

import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.DatosIdentidad;
import com.projects.kapikua_api.shared.identidad.ResumenUsuario;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Consultas de identidad que usan los demás servicios (Billetera, Evaluación, Crédito, Cumplimiento). */
public interface ConsultarUsuarioUseCase {
    Optional<DatosIdentidad> porId(UsuarioId usuarioId);

    /** Resumen de reporte de los usuarios pedidos (sin DNI completo). */
    List<ResumenUsuario> resumenes(Collection<Long> ids);

    /** Clientes registrados en [desde, hasta), del más reciente al más antiguo. */
    List<ResumenUsuario> clientesRegistrados(OffsetDateTime desde, OffsetDateTime hasta);

    String nombreEnmascarado(UsuarioId usuarioId);
}
