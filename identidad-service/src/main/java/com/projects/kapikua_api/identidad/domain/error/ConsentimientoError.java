package com.projects.kapikua_api.identidad.domain.error;

import com.projects.kapikua_api.shared.ErrorDominio;

public sealed interface ConsentimientoError extends ErrorDominio {
    record UsuarioNoEncontrado() implements ConsentimientoError {
        public String codigo()  { return "ID-13"; }
        public String mensaje() { return "No encontramos tu cuenta."; }
    }

    record GarantiaActiva() implements ConsentimientoError {
        public String codigo()  { return "ID-14"; }
        public String mensaje() {
            return "No puedes revocar tu garantía ni tu autorización de retención mientras respaldas un préstamo "
                    + "vigente. La revocación vale para préstamos futuros, cuando el préstamo esté pagado.";
        }
    }
}
