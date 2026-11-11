package br.mercador.recommendation.domain;

/**
 * Pesos extraidos da propria matriz de decisao, sem nenhum ser humano
 * (pesos-metodologia.md 3).
 *
 * <p>E porta de extensao pelo mesmo motivo do {@link ScoringStrategy}
 * (ADR-006): o trabalho precisa COMPARAR metodos de ponderacao, nao implementar
 * um. Varias implementacoes rodam sobre a MESMA matriz, e a tabela do capitulo
 * de resultados sai da comparacao.
 *
 * <h2>O que esta familia mede, e o que ela NAO mede</h2>
 *
 * <p>Ela mede <b>poder discriminante</b>, nao importancia. "Distancia tem peso
 * 0,40 porque varia bastante nestes 54 mercados" nao e afirmacao sobre o que as
 * pessoas valorizam — colete num bairro plano e denso e o peso da distancia
 * despenca, sem que a preferencia de ninguem tenha mudado. Quem mede
 * preferencia e o BWM ({@link PesosPorBwm}).
 *
 * <p>Essa ressalva nao e rodape: e o motivo de os quatro bracos do experimento
 * existirem em vez de um. Se este javadoc for lido como "aqui estao os pesos
 * certos", a leitura esta errada.
 */
public interface PonderacaoObjetiva {

    /** Nome curto, para a coluna da tabela de resultados. */
    String nome();

    Pesos pesos(MatrizDeDecisao matriz);
}
