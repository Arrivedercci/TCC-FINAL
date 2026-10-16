package br.mercador.recommendation.domain;

import java.util.Objects;

/**
 * Pesos elicitados pelo BWM, com os dois sinais de qualidade da elicitação.
 *
 * @param pesos          o vetor ótimo, já validado pela invariante de {@link Pesos}
 * @param xi             o ξ<sup>L</sup> do modelo linear (Rezaei, 2016). Zero
 *                       significa comparações perfeitamente consistentes; quanto
 *                       maior, mais o respondente se contradisse
 * @param ordemPreservada se o critério declarado como melhor realmente recebeu o
 *                       maior peso e o declarado como pior, o menor
 */
public record ResultadoBwm(Pesos pesos, double xi, boolean ordemPreservada) {

    public ResultadoBwm {
        Objects.requireNonNull(pesos, "pesos");
        if (xi < 0 || !Double.isFinite(xi)) {
            throw new IllegalArgumentException("xi inválido: " + xi);
        }
    }

    /**
     * Vale pedir ao respondente que revise as respostas?
     *
     * <p>O critério é a <b>ordem</b>, não o ξ. Isso não é escolha estética: foi
     * medido sobre a grade inteira das 729 comparações possíveis (1–9 nas três
     * perguntas), e o ξ <b>não separa</b> os casos contraditórios. Quem viola a
     * ordem tem ξ entre 0,009 e 0,530; quem respeita chega a 0,661. Qualquer
     * limiar sobre o ξ erraria nas duas direções ao mesmo tempo.
     *
     * <p>Já a ordem é um sinal limpo. Das 729 combinações, 106 violam a ordem, e
     * <b>todas</b> têm entrada inconsistente — nenhuma entrada consistente
     * ({@code a_BM × a_MW = a_BW}) viola. Mais: todas as 106 têm
     * {@code a_BM × a_MW > a_BW}, ou seja a cadeia pelo critério do meio implica
     * uma razão melhor-sobre-pior maior do que a que o respondente declarou
     * diretamente. É uma contradição interna, e dizer isso ao respondente é mais
     * útil que mostrar um número.
     *
     * <p>Exemplo mínimo: {@code a_BM = 1, a_BW = 1, a_MW = 2} — "o melhor empata
     * com o do meio", "o melhor empata com o pior", mas "o do meio vale o dobro
     * do pior". Não há vetor de pesos que satisfaça as três, e o ótimo do
     * programa linear dá ao critério do <i>meio</i> mais peso que ao declarado
     * melhor.
     *
     * <p>Nada disso invalida a elicitação: inconsistência é informação, e o ξ
     * continua sendo o indicador a <b>reportar</b> na metodologia, por ser o da
     * literatura.
     */
    public boolean mereceRevisao() {
        return !ordemPreservada;
    }

    /**
     * O ξ<sup>L</sup> do modelo linear <b>não</b> se divide pelo índice de
     * consistência tabelado (CI). A razão de consistência {@code CR = ξ* / CI}
     * pertence ao modelo NÃO linear de Rezaei (2015); aplicá-la ao ξ<sup>L</sup>
     * produz um número sem significado, e é um erro comum na literatura
     * aplicada. Este método existe para documentar isso onde alguém procuraria.
     */
    public double razaoDeConsistenciaNaoSeAplica() {
        throw new UnsupportedOperationException(
                "CR = xi*/CI e do modelo nao linear (Rezaei 2015). "
                        + "Este resultado vem do modelo linear (Rezaei 2016), "
                        + "onde o xi^L e reportado direto. Ver javadoc.");
    }
}
