package br.mercador.recommendation.domain;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Resultado da pontuacao de um mercado.
 *
 * <p>{@code score} e a forma de CUSTO: menor e melhor (ADR-007, forma A).
 * {@code nota} e a forma de BENEFICIO, para exibicao: maior e melhor.
 * Com pesos somando 1, vale {@code nota = (1 - score) * 100}.
 *
 * <p>{@code contribuicao} guarda quanto cada criterio somou ao score. E o que
 * torna a recomendacao explicavel sem trabalho extra - requisito, nao enfeite.
 */
public record Avaliacao(
        CandidatoMercado mercado,
        double score,
        Map<Criterio, Double> contribuicao
) {
    public Avaliacao {
        Objects.requireNonNull(mercado, "mercado");
        Objects.requireNonNull(contribuicao, "contribuicao");
        if (!Double.isFinite(score)) {
            throw new IllegalStateException("score nao finito para " + mercado.cnpj());
        }
        // Atencao: `new EnumMap<>(mapa)` lanca IllegalArgumentException quando o
        // mapa esta vazio e nao e um EnumMap - nao consegue inferir o tipo da
        // chave. Construir pela classe do enum evita a armadilha.
        EnumMap<Criterio, Double> copia = new EnumMap<>(Criterio.class);
        copia.putAll(contribuicao);
        contribuicao = Map.copyOf(copia);
    }

    /** Nota de 0 a 100 para exibicao ao usuario (forma de beneficio). */
    public double nota() {
        return (1.0 - score) * 100.0;
    }

    /** O criterio que mais pesou contra este mercado. */
    public Criterio criterioDominante() {
        return contribuicao.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(Criterio.PRECO);
    }
}
