package br.mercador.recommendation.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * As asserções sobre a grade inteira (9 x 9 x 9 = 729 combinações) não são
 * ilustrativas: são o resultado medido do solver, conferido contra uma
 * formulação independente do mesmo programa linear em scipy/HiGHS (diferença
 * máxima de 5e-13 no ξ e nos pesos). O que este teste trava é esse resultado.
 */
class PesosPorBwmTest {

    private static final Criterio MELHOR = Criterio.PRECO;
    private static final Criterio PIOR = Criterio.COMPLETUDE;
    private static final Criterio MEDIO = Criterio.DISTANCIA;

    private static final double TOLERANCIA = 1e-9;

    private static ComparacoesBwm comparacoes(int bm, int bw, int mw) {
        return new ComparacoesBwm(MELHOR, PIOR, bm, bw, mw);
    }

    private static List<ComparacoesBwm> grade() {
        List<ComparacoesBwm> todas = new ArrayList<>(729);
        for (int bm = ComparacoesBwm.MINIMO; bm <= ComparacoesBwm.MAXIMO; bm++) {
            for (int bw = ComparacoesBwm.MINIMO; bw <= ComparacoesBwm.MAXIMO; bw++) {
                for (int mw = ComparacoesBwm.MINIMO; mw <= ComparacoesBwm.MAXIMO; mw++) {
                    todas.add(comparacoes(bm, bw, mw));
                }
            }
        }
        return todas;
    }

    // ---------------------------------------------------------------- âncoras

    @Test
    @DisplayName("Entrada perfeitamente consistente devolve exatamente as razões informadas, com xi zero")
    void consistente_devolve_as_razoes_informadas() {
        // a_BM = 2, a_MW = 3, a_BW = 6 = 2 x 3. Logo w_B : w_M : w_W = 6 : 3 : 1.
        var r = PesosPorBwm.resolver(comparacoes(2, 6, 3));

        assertThat(r.xi()).isCloseTo(0.0, within(TOLERANCIA));
        assertThat(r.pesos().de(MELHOR)).isCloseTo(0.6, within(TOLERANCIA));
        assertThat(r.pesos().de(MEDIO)).isCloseTo(0.3, within(TOLERANCIA));
        assertThat(r.pesos().de(PIOR)).isCloseTo(0.1, within(TOLERANCIA));
        assertThat(r.ordemPreservada()).isTrue();
        assertThat(r.mereceRevisao()).isFalse();
    }

    @Test
    @DisplayName("Indiferença total (tudo 1) devolve pesos iguais, com xi zero")
    void indiferenca_total_devolve_pesos_iguais() {
        var r = PesosPorBwm.resolver(comparacoes(1, 1, 1));

        assertThat(r.xi()).isCloseTo(0.0, within(TOLERANCIA));
        assertThat(r.pesos().de(MELHOR)).isCloseTo(1.0 / 3, within(TOLERANCIA));
        assertThat(r.pesos().de(MEDIO)).isCloseTo(1.0 / 3, within(TOLERANCIA));
        assertThat(r.pesos().de(PIOR)).isCloseTo(1.0 / 3, within(TOLERANCIA));
        assertThat(r.ordemPreservada()).isTrue();
    }

    // ------------------------------------------------- propriedades na grade

    @Test
    @DisplayName("xi é zero exatamente quando a_BM x a_MW = a_BW, em todas as 729 combinações")
    void xi_zero_equivale_a_consistencia_cardinal() {
        for (ComparacoesBwm c : grade()) {
            boolean xiZero = PesosPorBwm.resolver(c).xi() < TOLERANCIA;

            assertThat(xiZero)
                    .as("xi == 0 para %s", c)
                    .isEqualTo(c.perfeitamenteConsistentes());
        }
    }

    @Test
    @DisplayName("Os pesos somam 1 em todas as 729 combinações")
    void pesos_somam_um_em_toda_a_grade() {
        for (ComparacoesBwm c : grade()) {
            var p = PesosPorBwm.resolver(c).pesos();

            assertThat(p.preco() + p.distancia() + p.completude())
                    .as("soma dos pesos para %s", c)
                    .isCloseTo(1.0, within(1e-12));
        }
    }

    @Test
    @DisplayName("Toda entrada consistente preserva a ordem melhor >= médio >= pior")
    void entrada_consistente_preserva_a_ordem() {
        for (ComparacoesBwm c : grade()) {
            if (!c.perfeitamenteConsistentes()) {
                continue;
            }

            assertThat(PesosPorBwm.resolver(c).ordemPreservada())
                    .as("ordem preservada para a entrada consistente %s", c)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("ACHADO: a ordem quebra em 106 das 729 combinações, e sempre por contradição do respondente")
    void a_quebra_de_ordem_e_sempre_contraditoria() {
        List<ComparacoesBwm> violam = new ArrayList<>();
        for (ComparacoesBwm c : grade()) {
            if (PesosPorBwm.resolver(c).mereceRevisao()) {
                violam.add(c);
            }
        }

        assertThat(violam).hasSize(106);
        assertThat(violam).noneMatch(ComparacoesBwm::perfeitamenteConsistentes);
        // A cadeia pelo critério do meio implica uma razão melhor-sobre-pior
        // maior do que a que o respondente declarou. É daí que vem a inversão:
        // nunca do caso oposto.
        assertThat(violam).allMatch(c -> c.melhorSobreMedio() * c.medioSobrePior() > c.melhorSobrePior());
    }

    @Test
    @DisplayName("O caso mínimo de contradição: B~M, B~W, mas M = 2W — o declarado melhor não fica o mais pesado")
    void caso_minimo_de_contradicao() {
        var r = PesosPorBwm.resolver(comparacoes(1, 1, 2));

        assertThat(r.pesos().de(MEDIO)).isGreaterThan(r.pesos().de(MELHOR));
        assertThat(r.ordemPreservada()).isFalse();
        assertThat(r.mereceRevisao()).isTrue();
    }

    @Test
    @DisplayName("POR QUE NÃO HÁ LIMIAR DE xi: as faixas de xi de quem viola e de quem respeita a ordem se sobrepõem")
    void xi_nao_separa_quem_viola_a_ordem() {
        double maiorXiDeQuemViola = 0;
        double menorXiDeQuemViola = Double.MAX_VALUE;
        double maiorXiDeQuemRespeita = 0;

        for (ComparacoesBwm c : grade()) {
            var r = PesosPorBwm.resolver(c);
            if (r.mereceRevisao()) {
                maiorXiDeQuemViola = Math.max(maiorXiDeQuemViola, r.xi());
                menorXiDeQuemViola = Math.min(menorXiDeQuemViola, r.xi());
            } else {
                maiorXiDeQuemRespeita = Math.max(maiorXiDeQuemRespeita, r.xi());
            }
        }

        // Existe quem respeite a ordem com xi maior que o maior xi de quem a
        // viola. Qualquer limiar sobre o xi erraria nas duas direções: deixaria
        // passar contradições com xi baixo e alarmaria entradas sadias com xi
        // alto. Por isso mereceRevisao() olha a ordem, não o xi.
        assertThat(maiorXiDeQuemRespeita).isGreaterThan(maiorXiDeQuemViola);
        assertThat(menorXiDeQuemViola).isLessThan(0.01);
    }

    // ------------------------------------------------------------ validações

    @Test
    @DisplayName("O melhor e o pior critério não podem ser o mesmo")
    void melhor_igual_ao_pior_e_rejeitado() {
        assertThatThrownBy(() -> new ComparacoesBwm(Criterio.PRECO, Criterio.PRECO, 1, 1, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("não podem ser o mesmo");
    }

    @Test
    @DisplayName("Valores fora da escala 1-9 são rejeitados")
    void fora_da_escala_e_rejeitado() {
        assertThatThrownBy(() -> comparacoes(0, 1, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("melhorSobreMedio");
        assertThatThrownBy(() -> comparacoes(1, 10, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("melhorSobrePior");
        assertThatThrownBy(() -> comparacoes(1, 1, -3))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("medioSobrePior");
    }

    @Test
    @DisplayName("A razão de consistência tabelada não se aplica ao modelo linear")
    void razao_de_consistencia_nao_se_aplica() {
        var r = PesosPorBwm.resolver(comparacoes(2, 6, 3));

        assertThatThrownBy(r::razaoDeConsistenciaNaoSeAplica)
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
