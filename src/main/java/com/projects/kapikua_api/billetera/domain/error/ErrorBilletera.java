package com.projects.kapikua_api.billetera.domain.error;

import com.projects.kapikua_api.shared.Dinero;
import com.projects.kapikua_api.shared.ErrorDominio;

public sealed interface ErrorBilletera extends ErrorDominio {

    record BilleteraYaExiste() implements ErrorBilletera {

        @Override
        public String codigo() {
            return "BI-00";
        }

        @Override
        public String mensaje() {
            return "El usuario o el celular ya tienen billetera";
        }
    }


    record BilleteraNoEncontrada() implements ErrorBilletera {

        @Override
        public String codigo() {
            return "BI-01";
        }
        @Override
        public String mensaje() {
            return "No encontramos tu billetera.";
        }
    }

    record BilleteraBloqueada() implements ErrorBilletera {

        @Override
        public String codigo() {
            return "BI-02";
        }

        @Override
        public String mensaje() {
            return "La billetera está bloqueada. Comunícate con atención al cliente.";
        }
    }

    record DestinatarioNoEncontrado() implements ErrorBilletera {

        @Override
        public String codigo() {
            return "BI-03";
        }


        @Override
        public String mensaje() {
            return "Ese número de celular no tiene una billetera Kapikua activa.";
        }
    }

    record NoEsNegocio() implements ErrorBilletera {

        @Override
        public String codigo() {
            return "BI-04";
        }

        @Override
        public String mensaje() {
            return "Ese número no corresponde a un negocio registrado en Kapikua.";
        }
    }

    record OperacionConSiMismo() implements ErrorBilletera {


        public String codigo() {
            return "BI-05";
        }

        public String mensaje() {
            return "No puedes enviarte dinero a tu propia billetera.";
        }
    }

    record MontoInvalido() implements ErrorBilletera {
        public String codigo() {
            return "BI-06";
        }

        public String mensaje() {
            return "Ingresa un monto mayor que cero, con hasta 2 decimales.";
        }
    }

    record SaldoInsuficiente() implements ErrorBilletera {
        public String codigo() {
            return "BI-07";
        }

        public String mensaje() {
            return "No tienes saldo disponible suficiente.";
        }
    }

    record TopePorOperacion(Dinero tope) implements ErrorBilletera {
        public String codigo() {
            return "BI-08";
        }

        public String mensaje() {
            return "Cada operación puede ser de hasta " + tope + ".";
        }
    }

    record TopeSaldoPropio(Dinero puedeRecibir) implements ErrorBilletera {
        public String codigo() {
            return "BI-09";
        }

        public String mensaje() {
            return "Tu saldo superaría el máximo permitido. Hoy puedes recibir hasta " + puedeRecibir + ".";
        }
    }

    record DestinoNoPuedeRecibir() implements ErrorBilletera {
        public String codigo() {
            return "BI-10";
        }

        public String mensaje() {
            return "El destinatario no puede recibir ese monto por el límite de saldo de la SBS.";
        }
    }

    record TopePagosMes(Dinero disponible) implements ErrorBilletera {
        public String codigo() {
            return "BI-12";
        }

        public String mensaje() {
            return "Superas el límite mensual de pagos y transferencias. Te quedan " + disponible + ".";
        }
    }

    record CodigoNoValido(String detalle) implements ErrorBilletera {
        public String codigo() {
            return "BI-14";
        }

        public String mensaje() {
            return detalle;
        }
    }

    record ReferenciaInvalida() implements ErrorBilletera {
        public String codigo() {
            return "BI-15";
        }

        public String mensaje() {
            return "La operación no es válida. Vuelve a empezar.";
        }
    }

    record CelularInvalido() implements ErrorBilletera {
        public String codigo() {
            return "BI-17";
        }

        public String mensaje() {
            return "El celular tiene 9 dígitos y empieza con 9.";
        }
    }

    record OperacionConcurrente() implements ErrorBilletera {
        public String codigo() {
            return "BI-18";
        }

        public String mensaje() {
            return "Hay otra operación en curso en tu billetera. Intenta de nuevo en unos segundos.";
        }
    }

    record ParametrosNoDisponibles() implements ErrorBilletera {
        public String codigo() {
            return "BI-16";
        }

        public String mensaje() {
            return "No es posible operar en este momento. Intenta más tarde.";
        }
    }

    record BilleteraRetenida() implements ErrorBilletera {
        public String codigo() {
            return "BI-19";
        }

        public String mensaje() {
            return "La billetera está retenida y solo puede recibir dinero.";
        }
    }

    record BilleteraYaActiva() implements ErrorBilletera {
        public String codigo() {
            return "BI-20";
        }

        public String mensaje() {
            return "La billetera ya está activa.";
        }
    }

    record BilleteraYaRetenida() implements ErrorBilletera {
        public String codigo() {
            return "BI-21";
        }

        public String mensaje() {
            return "La billetera ya está retenida.";
        }
    }

    record BilleteraYaBloqueada() implements ErrorBilletera {
        public String codigo() {
            return "BI-22";
        }

        public String mensaje() {
            return "La billetera ya se encuentra bloqueada.";
        }
    }

    record MotivoEstadoInvalido() implements ErrorBilletera {
        public String codigo() {
            return "BI-23";
        }

        public String mensaje() {
            return "Indica el motivo del cambio de estado de la billetera.";
        }
    }

    record SaldoApartadoInsuficiente() implements ErrorBilletera {

        public String codigo() {
            return "BI-24";
        }

        public String mensaje() {
            return "La billetera no tiene saldo apartado suficiente.";
        }
    }

    record TopeRecargasMes(Dinero disponible) implements ErrorBilletera {
        public String codigo() {
            return "BI-25";
        }

        public String mensaje() {
            return "Superas el límite mensual de recargas. Este mes puedes recargar hasta " + disponible + ".";
        }
    }

    record CanalNoDisponible() implements ErrorBilletera {
        public String codigo() {
            return "BI-26";
        }

        public String mensaje() {
            return "La red de recaudación no responde. No se generó el código; intenta más tarde.";
        }
    }

    record RecargaNoEncontrada() implements ErrorBilletera {
        public String codigo() {
            return "BI-27";
        }

        public String mensaje() {
            return "No encontramos esa recarga.";
        }
    }

    record NotificacionInvalida(String detalle) implements ErrorBilletera {
        public String codigo() {
            return "BI-28";
        }

        public String mensaje() {
            return "Notificación rechazada: " + detalle + ".";
        }
    }

    record MontoNoCoincide() implements ErrorBilletera {
        public String codigo() {
            return "BI-29";
        }

        public String mensaje() {
            return "El monto depositado no coincide con el de la recarga.";
        }
    }

    record RecargaCerrada(String estado) implements ErrorBilletera {
        public String codigo() {
            return "BI-30";
        }

        public String mensaje() {
            return "La recarga ya está " + estado.toLowerCase() + " y no admite otro depósito.";
        }
    }

    record SaldoTransitoInsuficiente() implements ErrorBilletera {
        public String codigo() {
            return "BI-31";
        }

        public String mensaje() {
            return "La billetera no tiene ese monto en tránsito.";
        }
    }

    record CciInvalido() implements ErrorBilletera {
        public String codigo() {
            return "BI-32";
        }

        public String mensaje() {
            return "El CCI tiene 20 dígitos.";
        }
    }

    record TitularDistinto() implements ErrorBilletera {
        public String codigo() {
            return "BI-33";
        }

        public String mensaje() {
            return "El banco indica que esa cuenta no está a tu nombre. Solo puedes retirar a una cuenta propia.";
        }
    }

    record BancoNoDisponible() implements ErrorBilletera {
        public String codigo() {
            return "BI-34";
        }

        public String mensaje() {
            return "El banco no responde. Intenta más tarde.";
        }
    }

    record SinCuentaDestino() implements ErrorBilletera {
        public String codigo() {
            return "BI-35";
        }

        public String mensaje() {
            return "Primero registra la cuenta bancaria propia a la que quieres retirar.";
        }
    }

    record RetiroNoEncontrado() implements ErrorBilletera {
        public String codigo() {
            return "BI-36";
        }

        public String mensaje() {
            return "No encontramos ese retiro.";
        }
    }

    record RetiroCerrado(String estado) implements ErrorBilletera {
        public String codigo() {
            return "BI-37";
        }

        public String mensaje() {
            return "El retiro ya está " + estado.toLowerCase() + ".";
        }
    }
}
