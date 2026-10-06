package br.mercador.recommendation.domain;

import java.util.List;

/**
 * Porta de extensao do motor de recomendacao (ADR-006).
 *
 * <p>Varias implementacoes rodam sobre a MESMA entrada, o que da a bancada
 * experimental do TCC: a estrategia ponderada contra os baselines ingenuos.
 */
public interface ScoringStrategy {

    /** Nome curto, usado nas tabelas de resultado dos experimentos. */
    String nome();

    /**
     * Ranqueia os candidatos. O primeiro da lista e a recomendacao.
     *
     * @return lista ordenada do melhor para o pior; vazia se nao ha candidatos
     */
    List<Avaliacao> ranquear(List<CandidatoMercado> candidatos, Pesos pesos);
}
