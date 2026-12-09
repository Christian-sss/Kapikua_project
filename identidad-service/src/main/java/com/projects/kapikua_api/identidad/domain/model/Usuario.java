package com.projects.kapikua_api.identidad.domain.model;

import com.projects.kapikua_api.shared.identidad.TipoConsentimiento;
import com.projects.kapikua_api.identidad.domain.error.RegistroError;
import com.projects.kapikua_api.shared.Result;
import com.projects.kapikua_api.shared.UsuarioId;
import lombok.AccessLevel;
import lombok.Getter;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Usuario de Kapikua (cliente o administrador) con sus consentimientos: un solo agregado. Al registrarse se valida la
 * identidad con RENIEC, la edad mínima y las listas restrictivas, y queda aceptado el consentimiento de términos.
 */
@Getter
public class Usuario {
    private static final int EDAD_MINIMA = 18;

    private Long id;

    private String dni;

    private String correo;

    private String passwordHash;

    private String nombres;

    private String apellidos;

    private LocalDate fechaNacimiento;

    private Rol rol;

    private boolean identidadValidada;

    private OffsetDateTime fechaValidacion;

    private boolean activo;

    private OffsetDateTime fechaCreacion;

    @Getter(AccessLevel.NONE)
    private List<Consentimiento> consentimientos = new ArrayList<>();

    private Usuario() {
    }

    /** Un usuario tal como está guardado (lo usa el adaptador de persistencia). */
    public static Usuario reconstituir(Long id, String dni, String correo, String passwordHash, String nombres,
                                       String apellidos, LocalDate fechaNacimiento, Rol rol, boolean identidadValidada,
                                       OffsetDateTime fechaValidacion, boolean activo, OffsetDateTime fechaCreacion,
                                       List<Consentimiento> consentimientos) {
        var u = new Usuario();
        u.id = id;
        u.dni = dni;
        u.correo = correo;
        u.passwordHash = passwordHash;
        u.nombres = nombres;
        u.apellidos = apellidos;
        u.fechaNacimiento = fechaNacimiento;
        u.rol = rol;
        u.identidadValidada = identidadValidada;
        u.fechaValidacion = fechaValidacion;
        u.activo = activo;
        u.fechaCreacion = fechaCreacion;
        u.consentimientos.addAll(consentimientos);
        return u;
    }

    public static Result<Usuario, RegistroError> registrar(DatosRegistroUsuario datos,
                                                           String passwordHash,
                                                           Optional<IdentidadVerificada> identidadReniec,
                                                           boolean figuraEnListas,
                                                           String versionTerminos,
                                                           OffsetDateTime ahora) {
        if (passwordHash == null || passwordHash.isBlank() || ahora == null) {
            throw new IllegalArgumentException("Faltan datos para registrar al usuario");
        }
        var hoy = ahora.toLocalDate();
        if (datos.validar(hoy) instanceof Result.Err<Void, RegistroError> err) {
            return Result.err(err.error());
        }
        if (identidadReniec.isEmpty()) {
            return Result.err(new RegistroError.DniNoValidado());
        }
        if (Period.between(datos.fechaNacimiento(), hoy).getYears() < EDAD_MINIMA) {
            return Result.err(new RegistroError.MenorDeEdad());
        }
        if (figuraEnListas) {
            return Result.err(new RegistroError.EnListasRestrictivas());
        }

        var u = new Usuario();
        u.dni = datos.dni();
        u.correo = datos.correo();
        u.passwordHash = passwordHash;
        u.nombres = identidadReniec.get().nombres();
        u.apellidos = identidadReniec.get().apellidos();
        u.fechaNacimiento = datos.fechaNacimiento();
        u.rol = Rol.CLIENTE;
        u.identidadValidada = true;
        u.fechaValidacion = ahora;
        u.activo = true;
        u.fechaCreacion = ahora;
        u.consentimientos.add(
                Consentimiento.otorgar(TipoConsentimiento.TERMINOS_SERVICIO, versionTerminos, ahora));
        return Result.ok(u);
    }

    public UsuarioId usuarioId() {
        if (id == null) throw new IllegalStateException("El usuario aún no se ha guardado");
        return new UsuarioId(id);
    }

    public String dniEnmascarado() {
        return "****" + dni.substring(dni.length() - 4);
    }

    public void otorgarConsentimiento(TipoConsentimiento tipo, String versionTexto, OffsetDateTime ahora) {
        if (tieneConsentimientoVigente(tipo)) return;
        consentimientos.add(Consentimiento.otorgar(tipo, versionTexto, ahora));
    }

    public void revocarConsentimiento(TipoConsentimiento tipo, OffsetDateTime ahora) {
        consentimientos.stream()
                .filter(c -> c.getTipo() == tipo && c.estaVigente())
                .forEach(c -> c.revocar(ahora));
    }

    public boolean tieneConsentimientoVigente(TipoConsentimiento tipo) {
        return consentimientos.stream().anyMatch(c -> c.getTipo() == tipo && c.estaVigente());
    }

    public List<Consentimiento> consentimientos() {
        return Collections.unmodifiableList(consentimientos);
    }
}
