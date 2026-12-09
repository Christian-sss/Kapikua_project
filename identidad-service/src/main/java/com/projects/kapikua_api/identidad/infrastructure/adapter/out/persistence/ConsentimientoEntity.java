package com.projects.kapikua_api.identidad.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;

/** Fila de {@code identidad.consentimiento}. La base solo admite cambiarle {@code revocado_en} (RNF-10). */
@Entity
@Table(schema = "identidad", name = "consentimiento")
class ConsentimientoEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    TipoConsentimiento tipo;

    @Column(name = "version_texto", nullable = false, length = 20)
    String versionTexto;

    @Column(name = "otorgado_en", nullable = false)
    OffsetDateTime otorgadoEn;

    @Column(name = "revocado_en")
    OffsetDateTime revocadoEn;

    protected ConsentimientoEntity() {
    }
}
