package br.mercador.experiment;

import br.mercador.recommendation.domain.Avaliacao;

import java.util.List;

/**
 * Quantas lojas empatam na nota dentro de um ranking.
 *
 * <p>Existe para sustentar uma leitura do τb de Kendall: o
 * {@code kendallTauB} compara POSICOES, e posicoes nunca empatam — duas lojas
 * de nota igual saem ordenadas pelo CNPJ ({@code WeightedScoring}), uma ordem
 * arbitraria. Sem empate de nota, o τb e o τ sem correcao, e a fracao de pares
 * na mesma ordem relativa e exatamente {@code (1 + τb) / 2}. Com empate, essa
 * leitura deixa de valer, e o artefato tem de dizer qual e o caso.
 */
record EmpatesDeNota(int mercados, int paresVizinhosEmpatados, double menorDiferenca) {

    /** Abaixo disto duas notas sao tratadas como iguais. */
    static final double TOLERANCIA = 1e-12;

    static final String CABECALHO =
            "mercados,pares_vizinhos_com_nota_igual,menor_diferenca_entre_vizinhas";

    /** O ranking ja vem ordenado por nota; basta olhar vizinhos. */
    static EmpatesDeNota de(List<Avaliacao> ranking) {
        int empates = 0;
        double menor = Double.NaN;
        for (int i = 1; i < ranking.size(); i++) {
            double diferenca = Math.abs(ranking.get(i).score() - ranking.get(i - 1).score());
            if (diferenca <= TOLERANCIA) {
                empates++;
            }
            menor = Double.isNaN(menor) ? diferenca : Math.min(menor, diferenca);
        }
        return new EmpatesDeNota(ranking.size(), empates, menor);
    }
}
