package br.mercador.recommendation.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Regras de imputacao")
class RegraDeImputacaoTest {

    private static List<BigDecimal> valores(String... v) {
        return java.util.Arrays.stream(v).map(BigDecimal::new).toList();
    }

    @Test
    @DisplayName("amostra par: a mediana e a media dos dois centrais, como PERCENTILE_CONT")
    void medianaPar() {
        assertThat(RegraDeImputacao.MEDIANA.referencia(valores("4", "1", "3", "2")))
                .isEqualByComparingTo("2.5");
    }

    @Test
    @DisplayName("amostra impar: a mediana e o valor central")
    void medianaImpar() {
        assertThat(RegraDeImputacao.MEDIANA.referencia(valores("3", "1", "2")))
                .isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("percentis por interpolacao linear (tipo 7, o do R e do NumPy)")
    void percentis() {
        var v = valores("1", "2", "3", "4");
        assertThat(RegraDeImputacao.PERCENTIL_25.referencia(v)).isEqualByComparingTo("1.75");
        assertThat(RegraDeImputacao.PERCENTIL_75.referencia(v)).isEqualByComparingTo("3.25");
    }

    @Test
    @DisplayName("media, minimo, maximo e zero")
    void demais() {
        var v = valores("5.79", "6.49", "9.09");
        assertThat(RegraDeImputacao.MEDIA.referencia(v)).isEqualByComparingTo("7.1233333333");
        assertThat(RegraDeImputacao.MINIMO.referencia(v)).isEqualByComparingTo("5.79");
        assertThat(RegraDeImputacao.MAXIMO.referencia(v)).isEqualByComparingTo("9.09");
        assertThat(RegraDeImputacao.ZERO.referencia(v)).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("sem nenhum preco na base nao ha referencia, em regra nenhuma")
    void semPreco() {
        for (RegraDeImputacao regra : RegraDeImputacao.values()) {
            assertThat(regra.referencia(List.of())).as(regra.name()).isNull();
        }
    }
}
