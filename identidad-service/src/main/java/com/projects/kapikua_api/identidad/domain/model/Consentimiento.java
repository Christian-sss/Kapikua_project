package com.projects.kapikua_api.identidad.domain.model;

import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import lombok.Getter;

import java.time.OffsetDateTime;

/** Un consentimiento otorgado: no se borra ni se cambia, solo se revoca (RNF-10). */
@Getter
public class Consentimiento {
    private Long id;

    private TipoConsentimiento tipo;

    private String versionTexto;

    private OffsetDateTime otorgadoEn;

    private OffsetDateTime revocadoEn;

    private Consentimiento() {
    }

    /** Un consentimiento tal como está guardado (lo usa el adaptador de persistencia). */
    public static Consentimiento reconstituir(Long id, TipoConsentimiento tipo, String versionTexto,
                                              OffsetDateTime otorgadoEn, OffsetDateTime revocadoEn) {
        var c = new Consentimiento();
        c.id = id;
        c.tipo = tipo;
        c.versionTexto = versionTexto;
        c.otorgadoEn = otorgadoEn;
        c.revocadoEn = revocadoEn;
        return c;
    }

    static Consentimiento otorgar(TipoConsentimiento tipo, String versionTexto, OffsetDateTime ahora) {
        if (tipo == null || versionTexto == null || versionTexto.isBlank() || ahora == null) {
            throw new IllegalArgumentException("Consentimiento incompleto");
        }
        var c = new Consentimiento();
        c.tipo = tipo;
        c.versionTexto = versionTexto;
        c.otorgadoEn = ahora;
        return c;
    }

    public boolean estaVigente() {
        return revocadoEn == null;
    }

    void revocar(OffsetDateTime ahora) {
        if (!estaVigente()) throw new IllegalStateException("El consentimiento ya fue revocado");
        this.revocadoEn = ahora;
    }
}
