package com.projects.kapikua_api.billetera.infrastructure.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Fila de billetera.recarga. Las reglas viven en model.Recarga. */
@Entity
@Table(schema = "billetera", name = "recarga")
@Getter
@Setter
@NoArgsConstructor
public class RecargaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "billetera_id", nullable = false)
    private Long billeteraId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    @Column(nullable = false, unique = true, length = 40)
    private String referencia;

    @Column(name = "codigo_pago", nullable = false, unique = true, length = 20)
    private String codigoPago;

    @Column(name = "referencia_proveedor", unique = true, length = 40)
    private String referenciaProveedor;

    @Column(nullable = false, length = 10)
    private String estado;

    @Column(name = "vence_en", nullable = false)
    private OffsetDateTime venceEn;

    @Column(name = "por_devolver", nullable = false)
    private boolean porDevolver;

    @Column(name = "transaccion_id", unique = true)
    private Long transaccionId;

    @Column(nullable = false)
    private OffsetDateTime fecha;

    @Column(name = "fecha_cierre")
    private OffsetDateTime fechaCierre;
}
