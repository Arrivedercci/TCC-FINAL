package br.mercador.recommendation.domain;

import java.util.Objects;

/**
 * Deriva {@link Pesos} de comparações par a par pelo BWM.
 *
 * <p>Implementa o <b>modelo linear</b> de Rezaei (2016, <i>Omega</i> 64,
 * 126–130), e não o original não linear (2015, <i>Omega</i> 53, 49–57). A
 * diferença não é cosmética: o modelo linear tem <b>solução única</b>, enquanto
 * o não linear pode devolver um intervalo de ótimos. Um trabalho que precisa
 * reportar <i>um</i> vetor reprodutível não pode conviver com a ambiguidade.
 *
 * <pre>
 *   min  ξ
 *   s.a. |w_B − a_Bj · w_j| ≤ ξ    ∀j
 *        |w_j − a_jW · w_W| ≤ ξ    ∀j
 *        Σ w_j = 1,  w_j ≥ 0
 * </pre>
 *
 * <p><b>Como é resolvido.</b> Com três critérios o programa tem quatro
 * variáveis (w_B, w_M, w_W, ξ) e uma igualdade, então substituindo
 * {@code w_W = 1 − w_B − w_M} sobram três incógnitas e dez desigualdades: seis
 * dos três valores absolutos, três de não-negatividade e {@code ξ ≥ 0}. O ótimo
 * de um programa linear está num vértice, e um vértice em três dimensões é a
 * interseção de três restrições ativas — então basta <b>enumerar as triplas</b>,
 * resolver cada sistema 3×3, descartar as infactíveis e tomar a de menor ξ. São
 * 120 triplas: exato, determinístico, e sem solver externo.
 *
 * <p>Isso preserva a propriedade do ADR-004 de que {@code recommendation.domain}
 * compila e roda com {@code javac} puro. <b>Vale só para n = 3.</b> Generalizar
 * para mais critérios exigiria um solver de verdade (simplex), porque o número
 * de triplas explode e a geometria deixa de ser trivial — quem for mexer nisso
 * deve trocar a enumeração, não estendê-la.
 */
public final class PesosPorBwm {

    /** Abaixo disto o sistema 3×3 é tratado como singular e a tripla, ignorada. */
    private static final double DETERMINANTE_MINIMO = 1e-9;

    /** Folga na checagem de factibilidade, para não descartar vértice legítimo. */
    private static final double FOLGA = 1e-7;

    private PesosPorBwm() {
    }

    public static ResultadoBwm resolver(ComparacoesBwm c) {
        Objects.requireNonNull(c, "comparacoes");

        double aBM = c.melhorSobreMedio();
        double aBW = c.melhorSobrePior();
        double aMW = c.medioSobrePior();

        // Cada linha e {a, b, cc, d}: a*wB + b*wM + cc*xi <= d.
        double[][] r = {
                // |w_B - a_BM * w_M| <= xi
                {1, -aBM, -1, 0},
                {-1, aBM, -1, 0},
                // |w_B - a_BW * w_W| <= xi, com w_W = 1 - w_B - w_M
                {1 + aBW, aBW, -1, aBW},
                {-(1 + aBW), -aBW, -1, -aBW},
                // |w_M - a_MW * w_W| <= xi
                {aMW, 1 + aMW, -1, aMW},
                {-aMW, -(1 + aMW), -1, -aMW},
                // w_B >= 0, w_M >= 0, w_W >= 0, xi >= 0
                {-1, 0, 0, 0},
                {0, -1, 0, 0},
                {1, 1, 0, 1},
                {0, 0, -1, 0},
        };

        double melhorXi = Double.POSITIVE_INFINITY;
        double melhorWb = Double.NaN;
        double melhorWm = Double.NaN;

        for (int i = 0; i < r.length; i++) {
            for (int j = i + 1; j < r.length; j++) {
                for (int k = j + 1; k < r.length; k++) {
                    double[] x = resolver3x3(r[i], r[j], r[k]);
                    if (x == null || !factivel(r, x)) {
                        continue;
                    }
                    if (x[2] < melhorXi) {
                        melhorXi = x[2];
                        melhorWb = x[0];
                        melhorWm = x[1];
                    }
                }
            }
        }

        if (!Double.isFinite(melhorXi)) {
            // Nao deve acontecer: a regiao e sempre nao-vazia (w uniforme com xi
            // grande satisfaz tudo). Se acontecer, e defeito aqui, nao entrada ruim.
            throw new IllegalStateException(
                    "BWM sem solução factível para " + c + " — defeito no solver");
        }

        double wB = Math.max(melhorWb, 0);
        double wM = Math.max(melhorWm, 0);
        double wW = Math.max(1 - melhorWb - melhorWm, 0);

        Pesos pesos = montar(c, wB, wM, wW);
        boolean ordem = pesos.de(c.melhor()) >= pesos.de(c.medio()) - FOLGA
                && pesos.de(c.medio()) >= pesos.de(c.pior()) - FOLGA;

        return new ResultadoBwm(pesos, Math.max(melhorXi, 0), ordem);
    }

    /**
     * Monta o {@link Pesos} colocando cada valor no critério certo.
     *
     * <p>Renormaliza de propósito: {@code Pesos} exige soma 1 com tolerância de
     * 1e-9, e a soma reconstruída de ponto flutuante pode escapar disso. Dividir
     * pela soma é mais honesto que alargar a tolerância da invariante.
     */
    private static Pesos montar(ComparacoesBwm c, double wB, double wM, double wW) {
        double soma = wB + wM + wW;
        double preco = 0;
        double distancia = 0;
        double completude = 0;

        for (Criterio criterio : Criterio.values()) {
            double peso;
            if (criterio == c.melhor()) {
                peso = wB / soma;
            } else if (criterio == c.pior()) {
                peso = wW / soma;
            } else {
                peso = wM / soma;
            }
            switch (criterio) {
                case PRECO -> preco = peso;
                case DISTANCIA -> distancia = peso;
                case COMPLETUDE -> completude = peso;
            }
        }
        return new Pesos(preco, distancia, completude);
    }

    /** Resolve o sistema das três restrições ativas por Cramer. Null se singular. */
    private static double[] resolver3x3(double[] p, double[] q, double[] s) {
        double det = determinante(
                p[0], p[1], p[2],
                q[0], q[1], q[2],
                s[0], s[1], s[2]);
        if (Math.abs(det) < DETERMINANTE_MINIMO) {
            return null;
        }
        double x = determinante(
                p[3], p[1], p[2],
                q[3], q[1], q[2],
                s[3], s[1], s[2]) / det;
        double y = determinante(
                p[0], p[3], p[2],
                q[0], q[3], q[2],
                s[0], s[3], s[2]) / det;
        double z = determinante(
                p[0], p[1], p[3],
                q[0], q[1], q[3],
                s[0], s[1], s[3]) / det;
        return new double[]{x, y, z};
    }

    private static double determinante(
            double a, double b, double c,
            double d, double e, double f,
            double g, double h, double i) {
        return a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
    }

    private static boolean factivel(double[][] linhas, double[] x) {
        for (double[] linha : linhas) {
            double lado = linha[0] * x[0] + linha[1] * x[1] + linha[2] * x[2];
            if (lado > linha[3] + FOLGA) {
                return false;
            }
        }
        return true;
    }
}
