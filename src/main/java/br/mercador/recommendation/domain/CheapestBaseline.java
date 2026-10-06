package br.mercador.recommendation.domain;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Baseline ingenuo: so preco, ignorando distancia e completude.
 *
 * <p>Existe para o capitulo de resultados. E contra ele que se mede se o
 * modelo ponderado vale a complexidade que adiciona.
 */
public final class CheapestBaseline implements ScoringStrategy {

    @Override
    public String nome() {
        return "CheapestBaseline";
    }

    @Override
    public List<Avaliacao> ranquear(List<CandidatoMercado> candidatos, Pesos pesosIgnorados) {
        if (candidatos.isEmpty()) {
            return List.of();
        }
        double[] precoNorm = Normalizador.minMax(candidatos.stream()
                .mapToDouble(c -> c.custoCesta().doubleValue())
                .toArray());

        List<Avaliacao> avaliacoes = new java.util.ArrayList<>(candidatos.size());
        for (int i = 0; i < candidatos.size(); i++) {
            Map<Criterio, Double> contribuicao = new EnumMap<>(Criterio.class);
            contribuicao.put(Criterio.PRECO, precoNorm[i]);
            contribuicao.put(Criterio.DISTANCIA, 0.0);
            contribuicao.put(Criterio.COMPLETUDE, 0.0);
            avaliacoes.add(new Avaliacao(candidatos.get(i), precoNorm[i], contribuicao));
        }
        avaliacoes.sort(Comparator
                .comparingDouble(Avaliacao::score)
                .thenComparing(a -> a.mercado().cnpj()));
        return List.copyOf(avaliacoes);
    }
}
