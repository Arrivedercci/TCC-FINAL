package br.mercador.recommendation.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NormalizadorTest {

    @Test
    @DisplayName("min-max mapeia o menor para 0 e o maior para 1")
    void min_max_basico() {
        assertThat(Normalizador.minMax(new double[]{10, 20, 30}))
                .containsExactly(0.0, 0.5, 1.0);
    }

    @Test
    @DisplayName("BUG CLASSICO: quando todos empatam, max == min e a divisao estouraria")
    void todos_iguais_nao_divide_por_zero() {
        double[] r = Normalizador.minMax(new double[]{7, 7, 7, 7});
        assertThat(r).containsExactly(0.0, 0.0, 0.0, 0.0);
        assertThat(r).doesNotContain(Double.NaN);
    }

    @Test
    @DisplayName("um unico valor nao produz NaN")
    void valor_unico() {
        assertThat(Normalizador.minMax(new double[]{42})).containsExactly(0.0);
    }

    @Test
    @DisplayName("array vazio devolve array vazio")
    void vazio() {
        assertThat(Normalizador.minMax(new double[]{})).isEmpty();
    }

    @Test
    @DisplayName("o aparo limita o efeito de um outlier absurdo")
    void aparo_por_percentil() {
        double[] comOutlier = {10, 11, 12, 13, 1000};

        double[] semAparo = Normalizador.minMax(comOutlier);
        // o outlier comprime todos os outros para perto de zero
        assertThat(semAparo[3]).isLessThan(0.01);

        double[] aparado = Normalizador.minMax(
                Normalizador.apararPorPercentil(comOutlier, 0.80));
        // aparado, o criterio volta a discriminar
        assertThat(aparado[3]).isGreaterThan(0.5);
    }

    @Test
    @DisplayName("percentil 1.0 desativa o aparo")
    void aparo_desativado() {
        double[] v = {1, 2, 3, 100};
        assertThat(Normalizador.apararPorPercentil(v, 1.0)).containsExactly(1, 2, 3, 100);
    }
}
