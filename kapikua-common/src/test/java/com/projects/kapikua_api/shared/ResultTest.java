package com.projects.kapikua_api.shared;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResultTest {

    record ErrorA(String detalle) implements ErrorDominio {
        public String codigo() { return "A"; }
        public String mensaje() { return detalle; }
    }

    record ErrorB(String detalle) implements ErrorDominio {
        public String codigo() { return "B"; }
        public String mensaje() { return detalle; }
    }

    @Test
    void mapTransformaElValorYDejaPasarElError() {
        assertThat(Result.<Integer, ErrorA>ok(2).map(n -> n * 10)).isEqualTo(Result.ok(20));
        assertThat(Result.<Integer, ErrorA>err(new ErrorA("x")).map(n -> n * 10)).isEqualTo(Result.err(new ErrorA("x")));
    }

    @Test
    void flatMapEncadenaYSeDetieneEnElPrimerError() {
        Result<Integer, ErrorA> ok = Result.ok(2);
        assertThat(ok.flatMap(n -> Result.ok(n + 1))).isEqualTo(Result.ok(3));
        assertThat(ok.flatMap(n -> Result.err(new ErrorA("falla")))).isEqualTo(Result.err(new ErrorA("falla")));

        var llamado = new boolean[]{false};
        Result<Integer, ErrorA> err = Result.err(new ErrorA("antes"));
        var resultado = err.flatMap(n -> {
            llamado[0] = true;
            return Result.ok(n);
        });
        assertThat(resultado).isEqualTo(Result.err(new ErrorA("antes")));
        assertThat(llamado[0]).isFalse();
    }

    @Test
    void mapErrTraduceElErrorYConservaElValor() {
        Result<Integer, ErrorA> ok = Result.ok(7);
        Result<Integer, ErrorA> err = Result.err(new ErrorA("sin saldo"));

        Result<Integer, ErrorB> okTraducido = ok.mapErr(e -> new ErrorB(e.mensaje()));
        Result<Integer, ErrorB> errTraducido = err.mapErr(e -> new ErrorB("billetera: " + e.mensaje()));

        assertThat(okTraducido).isEqualTo(Result.ok(7));
        assertThat(errTraducido).isEqualTo(Result.err(new ErrorB("billetera: sin saldo")));
    }

    @Test
    void unErrorNoPuedeSerNulo() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> Result.<Integer, ErrorA>err(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
