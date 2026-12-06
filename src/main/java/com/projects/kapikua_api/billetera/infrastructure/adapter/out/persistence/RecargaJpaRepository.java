package com.projects.kapikua_api.billetera.infrastructure.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RecargaJpaRepository extends JpaRepository<RecargaEntity, Long> {
    Optional<RecargaEntity> findByReferencia(String referencia);

    Optional<RecargaEntity> findByReferenciaProveedor(String referenciaProveedor);
}
