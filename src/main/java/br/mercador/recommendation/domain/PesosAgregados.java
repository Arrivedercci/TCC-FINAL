package br.mercador.recommendation.domain;

import java.util.List;
import java.util.Objects;

/**
 * Agrega os pesos de vários respondentes num único vetor.
 *
 * <h2>Por que agregar os pesos e não as comparações</h2>
 *
 * <p>No AHP, a prática consagrada é a média geométrica dos <b>julgamentos</b>
 * (Aczél e Saaty, 1983): agrega-se célula por célula a matriz de comparações e
 * resolve-se uma vez. No BWM isso <b>não se aplica</b>, por uma razão de
 * estrutura: cada respondente escolhe o seu próprio melhor e o seu próprio
 * pior critério. Se um diz melhor = preço e outro diz melhor = distância, o
 * {@code a_BM} de um e o do outro não são a mesma pergunta — são razões entre
 * pares diferentes de critérios. Tirar média entre eles somaria coisas que não
 * se comparam.
 *
 * <p>Logo a agregação é sobre os <b>pesos</b>: resolve-se um BWM por
 * respondente e combinam-se os vetores resultantes, que aí sim estão todos no
 * mesmo espaço (os três critérios, somando 1).
 *
 * <h2>Por que média geométrica e não aritmética</h2>
 *
 * <p>Peso é razão, não quantidade. Quem respondeu "preço vale 4 vezes a
 * completude" e quem respondeu "vale 1/4" descrevem desacordos simétricos; a
 * média aritmética de 4 e 1/4 dá 2,125, puxando o resultado para o lado de
 * quem deu o número grande, enquanto a geométrica dá 1 — o empate que a
 * simetria pede. É a única média que preserva a estrutura multiplicativa da
 * escala de Saaty, e é o que mantém a agregação coerente com o instrumento
 * que produziu os vetores.
 *
 * <h2>Pesos zero</h2>
 *
 * <p>Um único peso zero anularia aquele critério para o grupo inteiro, por
 * mais que os outros respondentes o valorizassem. O BWM nunca produz zero: o
 * menor peso possível em toda a grade das 729 combinações é 0,0526 (= 1/19,
 * no caso (9,9,9)), valor medido, não estimado. Então um zero aqui significa
 * que o vetor não veio de uma elicitação BWM, e é rejeitado em vez de
 * silenciosamente zerar o critério.
 */
public final class PesosAgregados {

    private PesosAgregados() {
    }

    /**
     * A média geométrica, critério por critério, renormalizada para somar 1.
     *
     * <p>A renormalização é necessária e inofensiva: a média geométrica de
     * vetores que somam 1 não soma 1 (só somaria se todos fossem idênticos), e
     * o que importa num vetor de pesos são as razões entre as componentes, que
     * a renormalização preserva.
     *
     * @param vetores um vetor por respondente, nenhum com peso zero
     * @throws IllegalArgumentException se a lista estiver vazia ou algum vetor
     *                                  tiver peso zero
     */
    public static Pesos mediaGeometrica(List<Pesos> vetores) {
        Objects.requireNonNull(vetores, "vetores");
        if (vetores.isEmpty()) {
            throw new IllegalArgumentException(
                    "Não há como agregar uma lista vazia de respondentes");
        }

        double preco = 1;
        double distancia = 1;
        double completude = 1;

        for (Pesos p : vetores) {
            exigirSemZero(p);
            preco *= p.preco();
            distancia *= p.distancia();
            completude *= p.completude();
        }

        double expoente = 1.0 / vetores.size();
        return normalizar(
                Math.pow(preco, expoente),
                Math.pow(distancia, expoente),
                Math.pow(completude, expoente));
    }

    private static void exigirSemZero(Pesos p) {
        for (Criterio criterio : Criterio.values()) {
            if (p.de(criterio) <= 0) {
                throw new IllegalArgumentException(
                        ("Peso zero em %s anularia o critério para o grupo inteiro. "
                                + "O BWM não produz zero (mínimo 1/19); este vetor "
                                + "não veio de uma elicitação BWM: %s")
                                .formatted(criterio, p));
            }
        }
    }

    /**
     * Divide pela soma e devolve um {@link Pesos}, absorvendo no último
     * componente o resíduo de ponto flutuante — a invariante de soma é exata
     * (tolerância 1e-9) e não pode depender de três divisões independentes.
     */
    private static Pesos normalizar(double preco, double distancia, double completude) {
        double soma = preco + distancia + completude;
        double p = preco / soma;
        double d = distancia / soma;
        return new Pesos(p, d, 1.0 - p - d);
    }
}
