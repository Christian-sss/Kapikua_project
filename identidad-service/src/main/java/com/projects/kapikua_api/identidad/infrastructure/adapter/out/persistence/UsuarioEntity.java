package com.projects.kapikua_api.identidad.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.identidad.domain.model.Rol;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/** Fila de {@code identidad.usuario}, con sus consentimientos en cascada (mismas columnas que antes del refactor). */
@Entity
@Table(schema = "identidad", name = "usuario")
class UsuarioEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false, unique = true, length = 8)
    String dni;

    @Column(nullable = false, unique = true, length = 150)
    String correo;

    @Column(name = "password_hash", nullable = false)
    String passwordHash;

    @Column(nullable = false, length = 100)
    String nombres;

    @Column(nullable = false, length = 100)
    String apellidos;

    @Column(name = "fecha_nacimiento", nullable = false)
    LocalDate fechaNacimiento;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    Rol rol;

    @Column(name = "identidad_validada", nullable = false)
    boolean identidadValidada;

    @Column(name = "fecha_validacion")
    OffsetDateTime fechaValidacion;

    @Column(nullable = false)
    boolean activo;

    @Column(name = "fecha_creacion", nullable = false)
    OffsetDateTime fechaCreacion;

    /**
     * Se cargan por lotes: al convertir una lista de usuarios (reportes) sus consentimientos llegan en pocas consultas,
     * no en una por usuario.
     */
    @OneToMany(cascade = CascadeType.ALL)
    @JoinColumn(name = "usuario_id", nullable = false, updatable = false)
    @BatchSize(size = 100)
    List<ConsentimientoEntity> consentimientos = new ArrayList<>();

    protected UsuarioEntity() {
    }
}
