package br.mercador.recommendation.domain;

import java.util.Objects;

/**
 * As comparacoes que o respondente fornece no BWM (Rezaei, 2015).
 *
 * <p>O respondente escolhe o critério <b>melhor</b> (mais importante) e o
 * <b>pior</b> (menos importante); o terceiro fica implícito. Depois compara,
 * numa escala de 1 a 9:
 *
 * <ul>
 *   <li>{@code melhorSobreMedio} — quanto o melhor supera o do meio (a_BM);</li>
 *   <li>{@code melhorSobrePior} — quanto o melhor supera o pior (a_BW);</li>
 *   <li>{@code medioSobrePior} — quanto o do meio supera o pior (a_MW).</li>
 * </ul>
 *
 * <p><b>São três comparações, não quatro.</b> O número geral do método é
 * {@code 2n - 3}, que para n = 3 dá 3. O formulário tem quatro células — duas
 * no vetor Best-to-Others e duas no Others-to-Worst, fora os dois valores 1
 * triviais — mas {@code a_BW} aparece nos dois vetores e é a mesma comparação.
 *
 * <p>A redundância não é desperdício: três comparações contra dois graus de
 * liberdade nos pesos (eles somam 1) deixam <b>uma</b> redundância, e é dela
 * que nasce o ξ. É o que mantém o indicador de consistência informativo com
 * n = 3, onde a razão de consistência do AHP é praticamente degenerada.
 */
public record ComparacoesBwm(
        Criterio melhor,
        Criterio pior,
        int melhorSobreMedio,
        int melhorSobrePior,
        int medioSobrePior
) {

    /** Limites da escala de Saaty, usada pelo BWM. */
    public static final int MINIMO = 1;
    public static final int MAXIMO = 9;

    public ComparacoesBwm {
        Objects.requireNonNull(melhor, "melhor");
        Objects.requireNonNull(pior, "pior");
        if (melhor == pior) {
            throw new IllegalArgumentException(
                    "O melhor e o pior critério não podem ser o mesmo: " + melhor);
        }
        exigirNaEscala(melhorSobreMedio, "melhorSobreMedio");
        exigirNaEscala(melhorSobrePior, "melhorSobrePior");
        exigirNaEscala(medioSobrePior, "medioSobrePior");
    }

    private static void exigirNaEscala(int valor, String campo) {
        if (valor < MINIMO || valor > MAXIMO) {
            throw new IllegalArgumentException(
                    "%s deve estar entre %d e %d, mas é %d"
                            .formatted(campo, MINIMO, MAXIMO, valor));
        }
    }

    /** O critério que não é nem o melhor nem o pior. */
    public Criterio medio() {
        for (Criterio c : Criterio.values()) {
            if (c != melhor && c != pior) {
                return c;
            }
        }
        throw new IllegalStateException(
                "Criterio tem de ter exatamente três valores para este cálculo");
    }

    /**
     * As comparações são perfeitamente consistentes?
     *
     * <p>Consistência cardinal no BWM: {@code a_BM × a_MW = a_BW}. Quando vale,
     * o ξ do modelo linear sai zero e os pesos saem exatamente nas razões
     * informadas. Útil como teste, não como validação de entrada —
     * inconsistência é informação, não erro.
     */
    public boolean perfeitamenteConsistentes() {
        return melhorSobreMedio * medioSobrePior == melhorSobrePior;
    }
}
