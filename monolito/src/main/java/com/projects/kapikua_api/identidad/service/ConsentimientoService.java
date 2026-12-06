package com.projects.kapikua_api.identidad.service;

import com.projects.kapikua_api.identidad.client.GarantiasAval;
import com.projects.kapikua_api.identidad.entity.TipoConsentimiento;
import com.projects.kapikua_api.identidad.error.ConsentimientoError;
import com.projects.kapikua_api.identidad.repository.UsuarioRepository;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

@Service
@Transactional
public class ConsentimientoService {

    private final UsuarioRepository usuarios;
    private final GarantiasAval garantias;
    private final Clock clock;
    private final String version;

    public ConsentimientoService(UsuarioRepository usuarios, GarantiasAval garantias, Clock clock,
                                 @Value("${kapikua.terminos.version:v1}") String version) {
        this.usuarios = usuarios;
        this.garantias = garantias;
        this.clock = clock;
        this.version = version;
    }

    public boolean otorgar(UsuarioId usuarioId, TipoConsentimiento tipo) {
        var usuario = usuarios.porId(usuarioId);
        usuario.ifPresent(u -> {
            u.otorgarConsentimiento(tipo, version, OffsetDateTime.now(clock));
            usuarios.save(u);
        });
        return usuario.isPresent();
    }

    /**
     * Revoca un consentimiento. El de garantía del aval, que incluye su autorización de retención, no se revoca
     * mientras respalda un préstamo vigente (RN-39).
     */
    public Result<Void, ConsentimientoError> revocar(UsuarioId usuarioId, TipoConsentimiento tipo) {
        var usuario = usuarios.porId(usuarioId);
        if (usuario.isEmpty()) return Result.err(new ConsentimientoError.UsuarioNoEncontrado());
        if (tipo == TipoConsentimiento.GARANTIA_AVAL && garantias.respaldaPrestamoVigente(usuarioId)) {
            return Result.err(new ConsentimientoError.GarantiaActiva());
        }
        usuario.get().revocarConsentimiento(tipo, OffsetDateTime.now(clock));
        usuarios.save(usuario.get());
        return Result.ok();
    }
}
