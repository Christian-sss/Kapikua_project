package com.projects.kapikua_api.identidad.application.service;

import com.projects.kapikua_api.identidad.application.port.in.ConsultarConsentimientosUseCase;
import com.projects.kapikua_api.identidad.application.port.in.ConsultarGarantiasAvalUseCase;
import com.projects.kapikua_api.identidad.application.port.in.OtorgarConsentimientoUseCase;
import com.projects.kapikua_api.identidad.application.port.in.RevocarConsentimientoUseCase;
import com.projects.kapikua_api.identidad.application.port.out.GarantiasAvalPort;
import com.projects.kapikua_api.identidad.application.port.out.UsuarioRepositoryPort;
import com.projects.kapikua_api.identidad.domain.error.ConsentimientoError;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

@Service
@Transactional
public class ConsentimientoService implements OtorgarConsentimientoUseCase, RevocarConsentimientoUseCase,
        ConsultarConsentimientosUseCase, ConsultarGarantiasAvalUseCase {
    private final UsuarioRepositoryPort usuarios;
    private final GarantiasAvalPort garantias;
    private final Clock clock;
    private final String version;

    public ConsentimientoService(UsuarioRepositoryPort usuarios, GarantiasAvalPort garantias, Clock clock,
                                 @Value("${kapikua.terminos.version:v1}") String version) {
        this.usuarios = usuarios;
        this.garantias = garantias;
        this.clock = clock;
        this.version = version;
    }

    @Override
    public boolean otorgar(UsuarioId usuarioId, TipoConsentimiento tipo) {
        var usuario = usuarios.porId(usuarioId);
        usuario.ifPresent(u -> {
            u.otorgarConsentimiento(tipo, version, OffsetDateTime.now(clock));
            usuarios.guardar(u);
        });
        return usuario.isPresent();
    }

    /**
     * Revoca un consentimiento. El de garantía del aval, que incluye su autorización de retención, no se revoca
     * mientras respalda un préstamo vigente (RN-39).
     */
    @Override
    public Result<Void, ConsentimientoError> revocar(UsuarioId usuarioId, TipoConsentimiento tipo) {
        var usuario = usuarios.porId(usuarioId);
        if (usuario.isEmpty()) return Result.err(new ConsentimientoError.UsuarioNoEncontrado());
        if (tipo == TipoConsentimiento.GARANTIA_AVAL && garantias.respaldaPrestamoVigente(usuarioId)) {
            return Result.err(new ConsentimientoError.GarantiaActiva());
        }
        usuario.get().revocarConsentimiento(tipo, OffsetDateTime.now(clock));
        usuarios.guardar(usuario.get());
        return Result.ok();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Set<TipoConsentimiento>> consentimientosVigentes(UsuarioId usuarioId) {
        return usuarios.porId(usuarioId).map(u -> {
            var vigentes = EnumSet.noneOf(TipoConsentimiento.class);
            for (var tipo : TipoConsentimiento.values()) if (u.tieneConsentimientoVigente(tipo)) vigentes.add(tipo);
            return vigentes;
        });
    }

    @Override
    @Transactional(readOnly = true)
    public boolean consentimientoVigente(UsuarioId usuarioId, TipoConsentimiento tipo) {
        return usuarios.porId(usuarioId).map(u -> u.tieneConsentimientoVigente(tipo)).orElse(false);
    }

    /** RN-39: la garantía del aval incluye su autorización de retención. */
    @Override
    @Transactional(readOnly = true)
    public Optional<Boolean> garantiaAvalVigente(UsuarioId usuarioId) {
        return consentimientosVigentes(usuarioId).map(v -> v.contains(TipoConsentimiento.GARANTIA_AVAL));
    }
}
