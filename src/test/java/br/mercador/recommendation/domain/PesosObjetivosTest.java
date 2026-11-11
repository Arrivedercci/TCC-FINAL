package br.mercador.recommendation.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Os tres metodos objetivos contra os numeros da {@code pesos-metodologia.md}
 * 3.1, que foram medidos por implementacao independente em Python.
 *
 * <p>A tolerancia e 0,001 porque e a precisao com que o documento reporta. Mais
 * frouxo que isso e o teste deixa de pegar erro de normalizacao; mais apertado
 * e ele falha por arredondamento do proprio documento.
 */
@DisplayName("ponderacao objetiva")
class PesosObjetivosTest {

    private static final double TOLERANCIA = 0.001;

    @Nested
    @DisplayName("braco classe cheia, acima do piso (a REFERENCIA da 8.1)")
    class ClasseCheiaAcimaDoPiso {

        private final MatrizDeDecisao matriz =
                MatrizDeFixture.carregar(MatrizDeFixture.CHEIA_ACIMA_DO_PISO);

        @Test
        @DisplayName("a matriz tem as 54 alternativas medidas")
        void tamanho() {
            assertThat(matriz.alternativas()).isEqualTo(54);
        }

        @Test
        @DisplayName("entropia: 0,028 / 0,781 / 0,191 — o colapso do preço")
        void entropia() {
            Pesos p = new PesosPorEntropia().pesos(matriz);

            // 2,8% para o preco num sistema cuja razao de existir e o preco.
            // O mecanismo e o CV ao quadrado: o custo de uma cesta de nove
            // itens e uma soma, e soma varia relativamente menos que as
            // parcelas.
            assertThat(p.preco()).isCloseTo(0.028, within());
            assertThat(p.distancia()).isCloseTo(0.781, within());
            assertThat(p.completude()).isCloseTo(0.191, within());
        }

        @Test
        @DisplayName("CRITIC: 0,210 / 0,403 / 0,386")
        void critic() {
            Pesos p = new PesosPorCritic().pesos(matriz);

            assertThat(p.preco()).isCloseTo(0.210, within());
            assertThat(p.distancia()).isCloseTo(0.403, within());
            assertThat(p.completude()).isCloseTo(0.386, within());
        }

        @Test
        @DisplayName("desvio-padrão: 0,254 / 0,306 / 0,440")
        void desvioPadrao() {
            Pesos p = new PesosPorDesvioPadrao().pesos(matriz);

            assertThat(p.preco()).isCloseTo(0.254, within());
            assertThat(p.distancia()).isCloseTo(0.306, within());
            assertThat(p.completude()).isCloseTo(0.440, within());
        }

        @Test
        @DisplayName("o CRITIC rebaixa o preço em relação ao desvio-padrão puro")
        void oConflitoFazTrabalho() {
            double critic = new PesosPorCritic().pesos(matriz).preco();
            double desvio = new PesosPorDesvioPadrao().pesos(matriz).preco();

            // 17% a menos. Este teste e a afirmacao de que o termo de conflito
            // do CRITIC esta FAZENDO algo neste conjunto — na base de 22/09, em
            // modo SKU, ele praticamente coincidia com o desvio-padrao, e a
            // metodologia concluia que ele nao fazia trabalho.
            assertThat(critic).isLessThan(desvio);
            assertThat(desvio - critic).isCloseTo(0.044, org.assertj.core.data.Offset.offset(0.003));
        }

        @Test
        @DisplayName("custo e completude estão ACOPLADOS: r = +0,682 na direção canônica")
        void correlacaoAltaEntreCustoECompletude() {
            double r = new PesosPorCritic()
                    .correlacao(matriz, Criterio.PRECO, Criterio.COMPLETUDE);

            // Na direcao natural isto e -0,682: mercado mais completo e mais
            // barato. E o mecanismo da classe-de-produto.md 9.3 por outro
            // angulo — os mercados que ficam completos com substituicao sao os
            // atacarejos, que sao os mais baratos.
            assertThat(r).isCloseTo(0.682, org.assertj.core.data.Offset.offset(0.002));
        }
    }

    @Nested
    @DisplayName("braco SKU, acima do piso (sensibilidade)")
    class SkuAcimaDoPiso {

        private final MatrizDeDecisao matriz =
                MatrizDeFixture.carregar(MatrizDeFixture.SKU_ACIMA_DO_PISO);

        @Test
        @DisplayName("38 alternativas, e o CRITIC quase não se distingue do desvio")
        void critidQuaseIgualAoDesvio() {
            assertThat(matriz.alternativas()).isEqualTo(38);
            double critic = new PesosPorCritic().pesos(matriz).preco();
            double desvio = new PesosPorDesvioPadrao().pesos(matriz).preco();

            // 0,276 contra 0,312: a diferenca e metade da do braco cheio. E a
            // razao numero 2 da decisao da 8.1 — com o braco SKU como
            // referencia, o CRITIC apareceria no capitulo sem exercer o que
            // tem de proprio.
            assertThat(critic).isCloseTo(0.276, within());
            assertThat(desvio).isCloseTo(0.312, within());
        }

        @Test
        @DisplayName("a correlação é metade da do braço cheio")
        void correlacaoMenor() {
            double r = new PesosPorCritic()
                    .correlacao(matriz, Criterio.PRECO, Criterio.COMPLETUDE);

            assertThat(r).isCloseTo(0.353, org.assertj.core.data.Offset.offset(0.002));
        }
    }

    @Nested
    @DisplayName("universo sem piso — o segundo caso, que pega erro dependente do N")
    class Universo {

        private final MatrizDeDecisao matriz =
                MatrizDeFixture.carregar(MatrizDeFixture.CHEIA_UNIVERSO);

        @Test
        @DisplayName("130 alternativas")
        void tamanho() {
            assertThat(matriz.alternativas()).isEqualTo(130);
        }

        @Test
        @DisplayName("a entropia INVERTE o critério dominante: completude 0,729")
        void entropiaInverte() {
            Pesos p = new PesosPorEntropia().pesos(matriz);

            // Acima do piso o dominante era distancia (0,781); no universo e
            // completude (0,729). A inversao e a confirmacao do mecanismo do
            // CV ao quadrado: sem o piso entram as lojas de completude baixa, o
            // CV da completude triplica, e o peso vai atras ao quadrado.
            assertThat(p.completude()).isCloseTo(0.729, within());
            assertThat(p.distancia()).isCloseTo(0.265, within());
            assertThat(p.preco()).isCloseTo(0.005, within());
            assertThat(p.completude()).isGreaterThan(p.distancia());
        }

        @Test
        @DisplayName("o CRITIC NÃO inverte: é o único estável entre os recortes")
        void criticEstavel() {
            Pesos universo = new PesosPorCritic().pesos(matriz);
            Pesos piso = new PesosPorCritic()
                    .pesos(MatrizDeFixture.carregar(MatrizDeFixture.CHEIA_ACIMA_DO_PISO));

            assertThat(universo.preco()).isCloseTo(0.177, within());
            assertThat(universo.distancia()).isCloseTo(0.404, within());
            assertThat(universo.completude()).isCloseTo(0.419, within());

            // Nenhum peso muda mais de 0,033, e a ORDEM dos criterios nao
            // troca. Esse contraste com a entropia vale mais que qualquer dos
            // dois vetores isolados: mostra que "objetivo" nao implica
            // "estavel".
            assertThat(Math.abs(universo.preco() - piso.preco())).isLessThan(0.034);
            assertThat(Math.abs(universo.distancia() - piso.distancia())).isLessThan(0.034);
            assertThat(Math.abs(universo.completude() - piso.completude())).isLessThan(0.034);
        }

        @Test
        @DisplayName("completude zero não derruba a entropia")
        void completudeZeroNaoDerruba() {
            // No universo em modo SKU existem mercados com completude 0,000, e
            // `0 * ln 0` tende a zero — e a convencao da propria formulacao.
            // Sem o cuidado, viria NaN e os tres pesos iriam com ele.
            Pesos p = new PesosPorEntropia()
                    .pesos(MatrizDeFixture.carregar(MatrizDeFixture.CHEIA_UNIVERSO));

            assertThat(p.preco() + p.distancia() + p.completude()).isCloseTo(1.0, within());
        }
    }

    @Nested
    @DisplayName("o aparo de outliers é escolha declarada, e muda o número")
    class Aparo {

        @Test
        @DisplayName("aparar no p95 move o preço do CRITIC de 0,210 para 0,225")
        void aparoMudaOPeso() {
            double semAparo = new PesosPorCritic()
                    .pesos(MatrizDeFixture.carregar(MatrizDeFixture.CHEIA_ACIMA_DO_PISO))
                    .preco();
            double comAparo = new PesosPorCritic()
                    .pesos(MatrizDeFixture.carregar(
                            MatrizDeFixture.CHEIA_ACIMA_DO_PISO, 0.95))
                    .preco();

            // O padrao e NAO aparar: se o peso objetivo dependesse do percentil
            // de aparo, ele nao estaria sendo extraido do dado e sim de uma
            // escolha de configuracao. A diferenca e pequena e nao e zero, e e
            // por isso que ela esta travada em teste em vez de ignorada.
            assertThat(semAparo).isCloseTo(0.210, within());
            assertThat(comAparo).isCloseTo(0.225, within());
        }

        @Test
        @DisplayName("o desvio-padrão também muda, mas a convenção de DIREÇÃO não o afeta")
        void direcaoNaoAfetaODesvio() {
            // Inverter uma coluna nao muda o desvio-padrao dela, entao este
            // metodo e o unico dos tres imune a convencao de direcao. Verifica
            // pela identidade: sigma da completude como custo e como beneficio.
            MatrizDeDecisao m = MatrizDeFixture.carregar(MatrizDeFixture.CHEIA_ACIMA_DO_PISO);
            double[] comoCusto = m.normalizada(Criterio.COMPLETUDE);
            double[] comoBeneficio = new double[comoCusto.length];
            for (int i = 0; i < comoCusto.length; i++) {
                comoBeneficio[i] = 1.0 - comoCusto[i];
            }

            assertThat(desvio(comoCusto)).isCloseTo(desvio(comoBeneficio), within());
        }

        private static double desvio(double[] v) {
            double m = 0;
            for (double x : v) {
                m += x;
            }
            m /= v.length;
            double s = 0;
            for (double x : v) {
                s += (x - m) * (x - m);
            }
            return Math.sqrt(s / (v.length - 1));
        }
    }

    @Nested
    @DisplayName("casos degenerados")
    class Degenerados {

        @Test
        @DisplayName("matriz vazia é recusada, em vez de devolver peso")
        void matrizVazia() {
            assertThatThrownBy(() -> MatrizDeDecisao.dasColunas(
                    new double[0], new double[0], new double[0]))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("nao ha dispersao a medir");
        }

        @Test
        @DisplayName("colunas de tamanhos diferentes são recusadas")
        void tamanhosDiferentes() {
            assertThatThrownBy(() -> MatrizDeDecisao.dasColunas(
                    new double[]{1, 2}, new double[]{1}, new double[]{1, 2}))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("mesmo numero de alternativas");
        }

        @Test
        @DisplayName("três colunas constantes: o CRITIC recusa em vez de inventar peso")
        void tresColunasConstantes() {
            MatrizDeDecisao m = MatrizDeDecisao.dasColunas(
                    new double[]{10, 10, 10}, new double[]{2, 2, 2},
                    new double[]{1, 1, 1});

            // Nao ha dispersao em nada: qualquer vetor de pesos seria
            // arbitrario, e devolver (1/3,1/3,1/3) afirmaria uma medicao que
            // nao aconteceu.
            assertThatThrownBy(() -> new PesosPorCritic().pesos(m))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("nao conseguiu distinguir nenhum criterio");
        }

        @Test
        @DisplayName("uma coluna constante não derruba: ela só não recebe peso")
        void umaColunaConstante() {
            MatrizDeDecisao m = MatrizDeDecisao.dasColunas(
                    new double[]{10, 20, 30}, new double[]{2, 2, 2},
                    new double[]{0.5, 0.8, 1.0});

            Pesos p = new PesosPorDesvioPadrao().pesos(m);

            // A distancia nao diferencia ninguem; min-max devolve zeros e o
            // sigma e zero. A convencao do projeto e "criterio que nao
            // diferencia nao penaliza".
            assertThat(p.distancia()).isZero();
            assertThat(p.preco() + p.completude()).isCloseTo(1.0, within());
        }

        @Test
        @DisplayName("valor negativo na entropia é recusado, não ignorado")
        void negativoNaEntropia() {
            MatrizDeDecisao m = MatrizDeDecisao.dasColunas(
                    new double[]{10, 20, 30}, new double[]{1, 2, 3},
                    new double[]{0.5, 0.8, 1.0});

            // Custo, quilometros e proporcao sao nao-negativos por construcao.
            // Se um negativo chegasse, `p` teria sinal e a entropia perderia
            // sentido — devolver um numero ali seria devolver algo que parece
            // peso e nao e.
            MatrizDeDecisao comNegativo = MatrizDeDecisao.dasColunas(
                    new double[]{-1, 20, 30}, new double[]{1, 2, 3},
                    new double[]{0.5, 0.8, 1.0});

            assertThat(new PesosPorEntropia().pesos(m)).isNotNull();
            assertThatThrownBy(() -> new PesosPorEntropia().pesos(comNegativo))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("valor negativo");
        }

        @Test
        @DisplayName("os três métodos sempre devolvem pesos que somam 1")
        void somamUm() {
            MatrizDeDecisao m = MatrizDeFixture.carregar(MatrizDeFixture.CHEIA_ACIMA_DO_PISO);

            // Nao e teste redundante com o construtor de Pesos: a soma e feita
            // com "a completude leva o resto" justamente para o construtor nao
            // recusar por 1e-17 acumulado em tres divisoes, e este teste trava
            // essa decisao.
            for (var metodo : java.util.List.of(new PesosPorEntropia(),
                    new PesosPorCritic(), new PesosPorDesvioPadrao())) {
                Pesos p = metodo.pesos(m);
                assertThat(p.preco() + p.distancia() + p.completude())
                        .as(metodo.nome())
                        .isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-12));
            }
        }
    }

    private static org.assertj.core.data.Offset<Double> within() {
        return org.assertj.core.data.Offset.offset(TOLERANCIA);
    }
}
