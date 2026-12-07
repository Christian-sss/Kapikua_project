package com.projects.kapikua_api.shared.identidad;

import java.time.OffsetDateTime;

/**
 * Lo mínimo de un usuario que necesitan los reportes del Administrador: nunca lleva el DNI completo, solo su versión
 * enmascarada ("****1234").
 */
public record ResumenUsuario(Long id, String dniEnmascarado, String nombre, OffsetDateTime fechaCreacion, boolean activo) {}
