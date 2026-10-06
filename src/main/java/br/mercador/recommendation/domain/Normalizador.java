package br.mercador.recommendation.domain;

import java.util.Arrays;

/**
 * Normalizacao dos criterios para [0,1] (ADR-007).
 *
 * <p>Classe pura, sem dependencia de framework. Dois cuidados nao obvios:
 * o caso degenerado {@code max == min} e o aparo de outliers.
 */
public final class Normalizador {

    private static final double EPSILON = 1e-12;

    private Normalizador() {
    }

    /**
     * Min-max sobre o conjunto de candidatos da consulta.
     *
     * <p>Quando todos os valores empatam, {@code max - min == 0} e a divisao
     * estouraria. Convencao do projeto: devolve 0 para todos, ou seja, o
     * criterio nao diferencia ninguem e nao deve penalizar ninguem.
     */
    public static double[] minMax(double[] valores) {
        double[] saida = new double[valores.length];
        if (valores.length == 0) {
            return saida;
        }
        double min = Arrays.stream(valores).min().orElseThrow();
        double max = Arrays.stream(valores).max().orElseThrow();
        double amplitude = max - min;

        if (amplitude <= EPSILON) {
            return saida; // todos zero
        }
        for (int i = 0; i < valores.length; i++) {
            saida[i] = (valores[i] - min) / amplitude;
        }
        return saida;
    }

    /**
     * Apara valores acima do percentil informado, trazendo-os ao teto.
     *
     * <p>Min-max e sensivel a outliers: um unico mercado absurdamente caro
     * comprime todos os outros para perto de zero e o criterio perde poder de
     * discriminacao. O aparo limita esse efeito.
     *
     * @param percentil em (0,1]; 1.0 desativa o aparo
     */
    public static double[] apararPorPercentil(double[] valores, double percentil) {
        if (percentil <= 0 || percentil > 1) {
            throw new IllegalArgumentException("percentil deve estar em (0,1]: " + percentil);
        }
        if (percentil == 1.0 || valores.length < 3) {
            return valores.clone();
        }
        double[] ordenados = valores.clone();
        Arrays.sort(ordenados);

        int indice = (int) Math.ceil(percentil * ordenados.length) - 1;
        indice = Math.max(0, Math.min(indice, ordenados.length - 1));
        double teto = ordenados[indice];

        return Arrays.stream(valores).map(v -> Math.min(v, teto)).toArray();
    }
}
