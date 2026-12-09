package com.projects.kapikua_api.cumplimiento.infrastructure.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Mapeo JPA de {@code cumplimiento.parametro}. Los parámetros se leen con {@code JdbcClient}
 * ({@link ParametroPersistenceAdapter}); esta entidad existe para que {@code ddl-auto=validate} siga comprobando al
 * arrancar que la tabla tiene las columnas esperadas, igual que antes.
 */
@Entity
@Immutable
@Table(schema = "cumplimiento", name = "parametro")
class ParametroEntity {
    @Id
    Long id;

    @Column(nullable = false, length = 40)
    String codigo;

    @Column(nullable = false, precision = 14, scale = 4)
    BigDecimal valor;

    @Column(name = "vigente_desde", nullable = false)
    LocalDate vigenteDesde;

    @Column(name = "vigente_hasta")
    LocalDate vigenteHasta;

    @Column(nullable = false, length = 150)
    String fuente;

    protected ParametroEntity() {}
}
