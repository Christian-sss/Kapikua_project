package com.projects.kapikua_api.cumplimiento.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Valor de un parámetro regulatorio con su vigencia (ADR-14): rige desde una fecha y hasta otra, o sin fin. */
public final class Parametro {
    private final Long id;
    private final String codigo;
    private final BigDecimal valor;
    private final LocalDate vigenteDesde;
    private final LocalDate vigenteHasta;
    private final String fuente;

    private Parametro(Long id, String codigo, BigDecimal valor, LocalDate vigenteDesde, LocalDate vigenteHasta,
                      String fuente) {
        this.id = id;
        this.codigo = codigo;
        this.valor = valor;
        this.vigenteDesde = vigenteDesde;
        this.vigenteHasta = vigenteHasta;
        this.fuente = fuente;
    }

    public static Parametro reconstituir(Long id, String codigo, BigDecimal valor, LocalDate vigenteDesde,
                                         LocalDate vigenteHasta, String fuente) {
        return new Parametro(id, codigo, valor, vigenteDesde, vigenteHasta, fuente);
    }

    public boolean estaVigente(LocalDate fecha) {
        return !fecha.isBefore(vigenteDesde) && (vigenteHasta == null || !fecha.isAfter(vigenteHasta));
    }

    public Long getId() { return id; }
    public String getCodigo() { return codigo; }
    public BigDecimal getValor() { return valor; }
    public LocalDate getVigenteDesde() { return vigenteDesde; }
    public LocalDate getVigenteHasta() { return vigenteHasta; }
    public String getFuente() { return fuente; }
}
