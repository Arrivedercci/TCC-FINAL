package br.mercador.recommendation.application;

import br.mercador.recommendation.domain.Avaliacao;
import br.mercador.recommendation.domain.Pesos;

import java.util.List;

/**
 * Ranking mais o contexto necessario para explicar um resultado vazio.
 *
 * <p>Distinguir os dois casos de "nenhuma recomendacao" importa: "nao ha
 * mercado no seu raio" e "ha mercados, mas nenhum tem metade da sua lista" pedem
 * respostas diferentes do usuario - aumentar o raio numa, afrouxar a exigencia
 * na outra. Uma lista vazia sem contexto nao deixa a interface dizer qual e.
 */
public record ResultadoRecomendacao(
        List<Avaliacao> ranking,
        String estrategia,
        Pesos pesos,
        int candidatosEncontrados,
        int eliminadosPeloPiso
) {
    public ResultadoRecomendacao {
        ranking = List.copyOf(ranking);
    }

    public boolean vazio() {
        return ranking.isEmpty();
    }

    public boolean nenhumMercadoPorPerto() {
        return candidatosEncontrados == 0;
    }

    public boolean todosReprovadosNaCompletude() {
        return candidatosEncontrados > 0 && ranking.isEmpty();
    }
}
