package com.projects.kapikua_api.billetera.infrastructure.adapter.out.persistence;

import com.projects.kapikua_api.billetera.application.port.out.RecargaRepositoryPort;
import com.projects.kapikua_api.billetera.domain.model.Recarga;
import com.projects.kapikua_api.shared.Dinero;
import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Lee y guarda recargas, convirtiendo entre la fila y el modelo. */
@Repository
public class RecargaPersistenceAdapter implements RecargaRepositoryPort {
    private final RecargaJpaRepository repositorio;
    private final JdbcClient jdbc;

    public RecargaPersistenceAdapter(RecargaJpaRepository repositorio, JdbcClient jdbc) {
        this.repositorio = repositorio;
        this.jdbc = jdbc;
    }

    @Override
    public List<Long> paraConciliar(OffsetDateTime desde, OffsetDateTime hasta) {
        return jdbc.sql("""
                        select id from billetera.recarga
                        where (fecha >= :desde and fecha < :hasta) or estado = 'PENDIENTE'
                        order by id""")
                .param("desde", desde).param("hasta", hasta)
                .query(Long.class).list();
    }

    @Override
    public Recarga guardar(Recarga recarga) {
        var fila = recarga.getId() == null ? new RecargaEntity() : repositorio.findById(recarga.getId())
                .orElseThrow(() -> new IllegalStateException("Recarga inexistente: " + recarga.getId()));
        fila.setBilleteraId(recarga.getBilleteraId());
        fila.setMonto(recarga.getMonto().valor());
        fila.setReferencia(recarga.getReferencia());
        fila.setCodigoPago(recarga.getCodigoPago());
        fila.setReferenciaProveedor(recarga.getReferenciaProveedor());
        fila.setEstado(recarga.getEstado());
        fila.setVenceEn(recarga.getVenceEn());
        fila.setPorDevolver(recarga.isPorDevolver());
        fila.setTransaccionId(recarga.getTransaccionId());
        fila.setFecha(recarga.getFecha());
        fila.setFechaCierre(recarga.getFechaCierre());
        return aModelo(repositorio.saveAndFlush(fila));
    }

    @Override
    public Optional<Recarga> porId(Long recargaId) {
        return repositorio.findById(recargaId).map(RecargaPersistenceAdapter::aModelo);
    }

    @Override
    public Optional<Recarga> porReferencia(String referencia) {
        return repositorio.findByReferencia(referencia).map(RecargaPersistenceAdapter::aModelo);
    }

    @Override
    public Optional<Recarga> porReferenciaProveedor(String referenciaProveedor) {
        return repositorio.findByReferenciaProveedor(referenciaProveedor).map(RecargaPersistenceAdapter::aModelo);
    }

    private static Recarga aModelo(RecargaEntity e) {
        return Recarga.reconstituir(e.getId(), e.getBilleteraId(), Dinero.de(e.getMonto()), e.getReferencia(),
                e.getCodigoPago(), e.getReferenciaProveedor(), e.getEstado(), e.getVenceEn(), e.isPorDevolver(),
                e.getTransaccionId(), e.getFecha(), e.getFechaCierre());
    }
}
