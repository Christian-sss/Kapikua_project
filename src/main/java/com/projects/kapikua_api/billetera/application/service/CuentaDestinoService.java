package com.projects.kapikua_api.billetera.application.service;

import com.projects.kapikua_api.billetera.application.port.in.CuentaDestinoUseCase;
import com.projects.kapikua_api.billetera.application.port.out.BilleteraRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.CanalRetiro;
import com.projects.kapikua_api.billetera.application.port.out.CuentaDestinoRepositoryPort;
import com.projects.kapikua_api.billetera.application.port.out.IdentidadTitular;
import com.projects.kapikua_api.billetera.domain.error.ErrorBilletera;
import com.projects.kapikua_api.billetera.domain.model.Billetera;
import com.projects.kapikua_api.billetera.domain.model.Cci;
import com.projects.kapikua_api.billetera.domain.model.CuentaDestino;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.puerto.CodigoUnSoloUso;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * RN-35: solo se retira a una cuenta (CCI) cuyo titular tiene el DNI del cliente, validado por el banco. Registrar o
 * cambiar la cuenta exige código de un solo uso.
 */
@Service
public class CuentaDestinoService implements CuentaDestinoUseCase {
    private final BilleteraRepositoryPort billeteras;
    private final CuentaDestinoRepositoryPort cuentas;
    private final CanalRetiro banco;
    private final IdentidadTitular identidad;
    private final CodigoUnSoloUso codigos;
    private final Clock clock;

    public CuentaDestinoService(BilleteraRepositoryPort billeteras, CuentaDestinoRepositoryPort cuentas,
                                CanalRetiro banco, IdentidadTitular identidad, CodigoUnSoloUso codigos, Clock clock) {
        this.billeteras = billeteras;
        this.cuentas = cuentas;
        this.banco = banco;
        this.identidad = identidad;
        this.codigos = codigos;
        this.clock = clock;
    }

    @Override
    public Optional<VistaCuenta> cuenta(UsuarioId usuarioId) {
        return billeteras.porUsuario(usuarioId).flatMap(b -> cuentas.deBilletera(b.getId()))
                .map(c -> new VistaCuenta(c.cci().enmascarado(), c.banco(), c.titular()));
    }

    @Override
    public Result<VerificacionCuenta, ErrorBilletera> verificar(UsuarioId usuarioId, String cci) {
        return validarConElBanco(usuarioId, cci).map(v -> new VerificacionCuenta(v.cci().numero(),
                v.cci().enmascarado(), v.titular().banco(), v.titular().titular(),
                codigos.generar(usuarioId, CodigoUnSoloUso.Proposito.CUENTA_DESTINO, v.cci().numero())));
    }

    @Override
    public Result<Void, ErrorBilletera> registrar(UsuarioId usuarioId, String cci, String codigo) {
        var numero = Cci.de(cci);
        if (numero instanceof Result.Err<Cci, ErrorBilletera> err) return Result.err(err.error());
        var validacion = codigos.validar(usuarioId, CodigoUnSoloUso.Proposito.CUENTA_DESTINO,
                ((Result.Ok<Cci, ErrorBilletera>) numero).valor().numero(), codigo);
        if (validacion instanceof Result.Err<Void, CodigoUnSoloUso.CodigoError> err) {
            return Result.err(new ErrorBilletera.CodigoNoValido(err.error().mensaje()));
        }
        return validarConElBanco(usuarioId, cci).map(v -> {
            cuentas.guardar(CuentaDestino.registrar(v.billetera().getId(), v.cci(), v.titular().banco(),
                    v.titular().titular(), OffsetDateTime.now(clock)));
            return null;
        });
    }

    private record Validada(Billetera billetera, Cci cci, CanalRetiro.TitularCuenta titular) {}

    private Result<Validada, ErrorBilletera> validarConElBanco(UsuarioId usuarioId, String texto) {
        var billetera = billeteras.porUsuario(usuarioId);
        if (billetera.isEmpty()) return Result.err(new ErrorBilletera.BilleteraNoEncontrada());
        return Cci.de(texto).flatMap(cci -> {
            var titular = banco.validarTitular(cci, identidad.dni(usuarioId));
            if (titular.isEmpty()) return Result.err(new ErrorBilletera.BancoNoDisponible());
            if (!titular.get().coincide()) return Result.err(new ErrorBilletera.TitularDistinto());
            return Result.ok(new Validada(billetera.get(), cci, titular.get()));
        });
    }
}
