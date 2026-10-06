package br.mercador.recommendation.domain;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Baseline ingenuo: so distancia. O comportamento de quem vai no mercado da esquina. */
public final class NearestBaseline implements ScoringStrategy {

    @Override
    public String nome() {
        return "NearestBaseline";
    }

    @Override
    public List<Avaliacao> ranquear(List<CandidatoMercado> candidatos, Pesos pesosIgnorados) {
        if (candidatos.isEmpty()) {
            return List.of();
        }
        double[] distanciaNorm = Normalizador.minMax(candidatos.stream()
                .mapToDouble(CandidatoMercado::distanciaKm)
                .toArray());

        List<Avaliacao> avaliacoes = new java.util.ArrayList<>(candidatos.size());
        for (int i = 0; i < candidatos.size(); i++) {
            Map<Criterio, Double> contribuicao = new EnumMap<>(Criterio.class);
            contribuicao.put(Criterio.PRECO, 0.0);
            contribuicao.put(Criterio.DISTANCIA, distanciaNorm[i]);
            contribuicao.put(Criterio.COMPLETUDE, 0.0);
            avaliacoes.add(new Avaliacao(candidatos.get(i), distanciaNorm[i], contribuicao));
        }
        avaliacoes.sort(Comparator
                .comparingDouble(Avaliacao::score)
                .thenComparing(a -> a.mercado().cnpj()));
        return List.copyOf(avaliacoes);
    }
}
