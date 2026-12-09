package br.mercador.recommendation.domain;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No pacote do dominio para alcancar {@code resolver}, que recebe penalidades
 * prontas: e o jeito de montar casos com otimo conhecido sem depender da
 * normalizacao.
 */
@DisplayName("Vencedores potenciais (programacao linear)")
class VencedoresPotenciaisTest {

    private static final WeightedScoring MOTOR = new WeightedScoring(1.0, 0.0);

    private static CandidatoMercado mercado(String cnpj, double custo,
                                            double distancia, double completude) {
        return CandidatoMercado.sintetico(cnpj, "Mercado " + cnpj, null,
                BigDecimal.valueOf(custo), distancia, completude);
    }

    @Test
    @DisplayName("duas lojas completas: cada uma vence pondo todo o peso no criterio em que e melhor")
    void duasLojasCompletas() {
        // A e a mais perto e mais cara; B a mais barata e mais longe. Os numeros
        // sao os do Sendas e do Atakarejo no levantamento de 10/11.
        double[][] p = {{0.1763, 0.0, 0.0}, {0.0, 0.4603, 0.0}};

        double[] a = VencedoresPotenciais.resolver(List.of("A", "B"), p, 0);
        double[] b = VencedoresPotenciais.resolver(List.of("A", "B"), p, 1);

        // Vantagem maxima de A: todo o peso na distancia, onde B perde 0,4603.
        assertThat(a[0]).isCloseTo(0.4603, Offset.offset(1e-9));
        assertThat(a[2]).isCloseTo(1.0, Offset.offset(1e-9));
        // De B: todo o peso no preco.
        assertThat(b[0]).isCloseTo(0.1763, Offset.offset(1e-9));
        assertThat(b[1]).isCloseTo(1.0, Offset.offset(1e-9));
    }

    @Test
    @DisplayName("loja dominada que so empata no vertice da completude: margem zero")
    void soEmpataNoVertice() {
        // C e pior que A em preco e pior que B em distancia, mas tambem tem a
        // cesta completa: com todo o peso na completude, as tres empatam.
        double[][] p = {{0.1763, 0.0, 0.0}, {0.0, 0.4603, 0.0}, {0.3, 0.6, 0.0}};

        double[] c = VencedoresPotenciais.resolver(List.of("A", "B", "C"), p, 2);

        assertThat(c[0]).isCloseTo(0.0, Offset.offset(1e-12));
        assertThat(c[3]).isCloseTo(1.0, Offset.offset(1e-12));
    }

    @Test
    @DisplayName("loja dominada e incompleta: nunca vence")
    void nuncaVence() {
        var resultado = new VencedoresPotenciais(MOTOR).analisar(List.of(
                mercado("A", 80, 0.5, 1.0),
                mercado("B", 70, 2.5, 1.0),
                mercado("C", 90, 3.0, 0.5)));

        assertThat(resultado).filteredOn(r -> r.cnpj().equals("C"))
                .singleElement()
                .satisfies(r -> {
                    assertThat(r.situacao()).isEqualTo(VencedoresPotenciais.Situacao.NUNCA_VENCE);
                    assertThat(r.margem()).isNegative();
                });
    }

    @Test
    @DisplayName("penalidades identicas: o CNPJ menor vence, como no ranking")
    void desempatePorCnpj() {
        double[][] p = {{0.2, 0.3, 0.0}, {0.2, 0.3, 0.0}};

        assertThat(VencedoresPotenciais.resolver(List.of("B", "A"), p, 1)[0]).isPositive();
        assertThat(VencedoresPotenciais.resolver(List.of("B", "A"), p, 0)[0])
                .isCloseTo(0.0, Offset.offset(1e-12));
    }

    @Test
    @DisplayName("a margem e o maximo do pior caso, conferido por grade fina no simplex")
    void confereComGrade() {
        Random r = new Random(3);
        for (int rep = 0; rep < 50; rep++) {
            int n = 2 + r.nextInt(10);
            double[][] p = new double[n][3];
            List<String> cnpjs = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < 3; j++) {
                    p[i][j] = r.nextDouble();
                }
                cnpjs.add("C" + i);
            }
            for (int k = 0; k < n; k++) {
                double lp = VencedoresPotenciais.resolver(cnpjs, p, k)[0];
                double grade = melhorNaGrade(p, k, 200);
                // A grade nunca passa do otimo e chega perto dele.
                assertThat(grade).isLessThanOrEqualTo(lp + 1e-9);
                assertThat(lp - grade).isLessThan(0.01);
            }
        }
    }

    @Test
    @DisplayName("todo mercado que vence em algum sorteio do SMAA tem margem positiva")
    void concordaComOSmaa() {
        Random r = new Random(11);
        List<CandidatoMercado> candidatos = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            candidatos.add(mercado("M%02d".formatted(i), 60 + 30 * r.nextDouble(),
                    3 * r.nextDouble(), 0.5 + 0.5 * r.nextInt(3) / 2.0));
        }
        var lp = new VencedoresPotenciais(MOTOR).analisar(candidatos);
        var smaa = new Smaa(20261110, 100_000).analisar(candidatos, MOTOR);

        for (var a : smaa.porMercado()) {
            if (a.vitorias() > 0) {
                assertThat(lp).filteredOn(v -> v.cnpj().equals(a.cnpj()))
                        .singleElement()
                        .extracting(VencedoresPotenciais.Resultado::situacao)
                        .isEqualTo(VencedoresPotenciais.Situacao.VENCE);
            }
        }
    }

    @Test
    @DisplayName("o piso do motor vale tambem aqui: loja abaixo do piso nao aparece")
    void respeitaOPiso() {
        var resultado = new VencedoresPotenciais(new WeightedScoring(1.0, 0.5)).analisar(List.of(
                mercado("A", 80, 0.5, 1.0),
                mercado("B", 70, 2.5, 1.0),
                mercado("C", 10, 0.1, 0.2)));

        assertThat(resultado).extracting(VencedoresPotenciais.Resultado::cnpj)
                .containsExactlyInAnyOrder("A", "B");
    }

    private static double melhorNaGrade(double[][] p, int k, int passos) {
        double melhor = Double.NEGATIVE_INFINITY;
        for (int i = 0; i <= passos; i++) {
            for (int j = 0; j <= passos - i; j++) {
                double x = i / (double) passos;
                double y = j / (double) passos;
                double z = 1 - x - y;
                double pior = Double.POSITIVE_INFINITY;
                for (int o = 0; o < p.length; o++) {
                    if (o == k) {
                        continue;
                    }
                    pior = Math.min(pior, (p[o][0] - p[k][0]) * x
                            + (p[o][1] - p[k][1]) * y + (p[o][2] - p[k][2]) * z);
                }
                melhor = Math.max(melhor, pior);
            }
        }
        return melhor;
    }
}
