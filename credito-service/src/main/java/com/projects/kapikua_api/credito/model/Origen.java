package com.projects.kapikua_api.credito.model;

public enum Origen {
    DEUDOR,
    AVAL,
    /** Retenido al deudor y transferido a su aval para reembolsarle lo que pagó (RN-33). Solo en retenciones. */
    REEMBOLSO_AVAL
}
