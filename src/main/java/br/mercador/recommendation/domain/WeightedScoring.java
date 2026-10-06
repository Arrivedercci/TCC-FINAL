package br.mercador.recommendation.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pontuacao Ponderada - a estrategia principal (ADR-007).
 *
 * <pre>
 * Score(m) = w_dist  * Distancia_norm(m)
 *          + w_preco * Preco_norm(m)
 *          + w_compl * (1 - Completude_norm(m))
 * </pre>
 *
 * <p>Repare no {@code 1 -} do termo de completude. Preco e distancia sao
 * criterios de CUSTO (menor e melhor); completude e de BENEFICIO (maior e
 * melhor). Somar os tres na mesma direcao faria um mercado mais completo
 * ficar pior colocado. Com a inversao, o score inteiro passa a ser de custo e
 * o melhor mercado e o de MENOR score.
 *
 * <h2>Piso de completude</h2>
 *
 * <p>A soma ponderada admite COMPENSACAO TOTAL entre criterios, e isso produz
 * resultados absurdos na pratica. Exemplo MEDIDO, com os pesos padrao:
 *
 * <pre>
 *   VAZIO  custo 50, 1 km, completude 0,00  -&gt; score 0,30  (vence)
 *   BOM    custo 60, 2 km, completude 1,00  -&gt; score 0,70
 * </pre>
 *
 * <p>Um mercado que nao tem NENHUM item da lista ganha por ser barato e perto.
 * O piso corta esses candidatos ANTES da pontuacao, em vez de trocar o metodo.
 * Use {@link #semPisoDeCompletude()} para reproduzir a soma ponderada pura nos
 * experimentos de comparacao da monografia.
 */
public final class WeightedScoring implements ScoringStrategy {

    /** Percentil de aparo de outliers na normalizacao. 1.0 desativa. */
    private final double percentilCorte;

    /** Completude minima para um mercado ser sequer considerado. 0.0 desativa. */
    private final double completudeMinima;

    public WeightedScoring() {
        this(0.95, 0.5);
    }

    public WeightedScoring(double percentilCorte) {
        this(percentilCorte, 0.5);
    }

    public WeightedScoring(double percentilCorte, double completudeMinima) {
        if (percentilCorte <= 0 || percentilCorte > 1) {
            throw new IllegalArgumentException("percentilCorte deve estar em (0,1]: " + percentilCorte);
        }
        if (completudeMinima < 0 || completudeMinima > 1) {
            throw new IllegalArgumentException("completudeMinima deve estar em [0,1]: " + completudeMinima);
        }
        this.percentilCorte = percentilCorte;
        this.completudeMinima = completudeMinima;
    }

    /** Soma ponderada pura, sem piso - para os experimentos da monografia. */
    public static WeightedScoring semPisoDeCompletude() {
        return new WeightedScoring(0.95, 0.0);
    }

    @Override
    public String nome() {
        return "WeightedScoring(piso=%.2f)".formatted(completudeMinima);
    }

    /**
     * Ranqueia os candidatos que passam do piso de completude.
     *
     * <p>Pode devolver lista VAZIA quando nenhum mercado atinge o piso. Cabe a
     * camada de aplicacao relaxar o piso e consultar de novo - o motor nao
     * decide sozinho por baixar o criterio.
     */
    @Override
    public List<Avaliacao> ranquear(List<CandidatoMercado> candidatos, Pesos pesos) {
        Objects.requireNonNull(candidatos, "candidatos");
        Objects.requireNonNull(pesos, "pesos");

        List<CandidatoMercado> elegiveis = candidatos.stream()
                .filter(c -> c.completude() >= completudeMinima)
                .toList();

        if (elegiveis.isEmpty()) {
            return List.of();
        }

        double[] custos = elegiveis.stream()
                .mapToDouble(c -> c.custoCesta().doubleValue())
                .toArray();
        double[] distancias = elegiveis.stream()
                .mapToDouble(CandidatoMercado::distanciaKm)
                .toArray();

        double[] precoNorm = Normalizador.minMax(
                Normalizador.apararPorPercentil(custos, percentilCorte));
        double[] distanciaNorm = Normalizador.minMax(
                Normalizador.apararPorPercentil(distancias, percentilCorte));

        List<Avaliacao> avaliacoes = new ArrayList<>(elegiveis.size());
        for (int i = 0; i < elegiveis.size(); i++) {
            CandidatoMercado candidato = elegiveis.get(i);

            Map<Criterio, Double> contribuicao = new EnumMap<>(Criterio.class);
            contribuicao.put(Criterio.PRECO, pesos.preco() * precoNorm[i]);
            contribuicao.put(Criterio.DISTANCIA, pesos.distancia() * distanciaNorm[i]);
            // Completude e o unico criterio de beneficio: invertido aqui.
            contribuicao.put(Criterio.COMPLETUDE,
                    pesos.completude() * (1.0 - candidato.completude()));

            double score = contribuicao.values().stream()
                    .mapToDouble(Double::doubleValue)
                    .sum();

            avaliacoes.add(new Avaliacao(candidato, score, contribuicao));
        }

        avaliacoes.sort(Comparator
                .comparingDouble(Avaliacao::score)
                .thenComparing(a -> a.mercado().cnpj()));

        return List.copyOf(avaliacoes);
    }
}
