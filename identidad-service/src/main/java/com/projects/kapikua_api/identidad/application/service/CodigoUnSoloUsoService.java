package com.projects.kapikua_api.identidad.application.service;

import com.projects.kapikua_api.identidad.application.port.in.GenerarCodigoUseCase;
import com.projects.kapikua_api.identidad.application.port.in.ValidarCodigoUseCase;
import com.projects.kapikua_api.identidad.application.port.out.CodigoRepositoryPort;
import com.projects.kapikua_api.identidad.domain.model.CodigoEmitido;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.CodigoError;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso.Proposito;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;

/** Códigos de un solo uso (OTP) que billetera y créditos piden para confirmar una operación. */
@Service
public class CodigoUnSoloUsoService implements GenerarCodigoUseCase, ValidarCodigoUseCase {
    private final CodigoRepositoryPort codigos;
    private final SecureRandom aleatorio = new SecureRandom();
    private final Duration vigencia;
    private final Clock clock;

    public CodigoUnSoloUsoService(CodigoRepositoryPort codigos, @Value("${kapikua.codigo.minutos:5}") long minutos,
                                  Clock clock) {
        this.codigos = codigos;
        this.vigencia = Duration.ofMinutes(minutos);
        this.clock = clock;
    }

    @Override
    public String generar(UsuarioId usuarioId, Proposito proposito, String detalleOperacion) {
        var codigo = CodigoEmitido.nuevo(aleatorio, detalleOperacion, clock.instant().plus(vigencia));
        codigos.guardar(usuarioId, proposito, codigo);
        return codigo.codigo();
    }

    @Override
    public Result<Void, CodigoError> validar(UsuarioId usuarioId, Proposito proposito, String detalleOperacion,
                                             String codigo) {
        var ahora = clock.instant();
        return codigos.verificar(usuarioId, proposito, vigente -> vigente
                .map(emitido -> emitido.verificar(codigo, detalleOperacion, ahora))
                .orElseGet(() -> Result.err(new CodigoError.Vencido())));
    }
}
