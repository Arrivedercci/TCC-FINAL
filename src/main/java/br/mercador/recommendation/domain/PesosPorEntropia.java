package br.mercador.recommendation.domain;

/**
 * Pesos por entropia de Shannon (Zeleny, 1982; Hwang &amp; Yoon, 1981).
 *
 * <pre>
 *   p_ij = x_ij / sum_i x_ij
 *   e_j  = -k * sum_i p_ij * ln p_ij,   k = 1 / ln m
 *   d_j  = 1 - e_j
 *   w_j  = d_j / sum_j d_j
 * </pre>
 *
 * <h2>Opera sobre MAGNITUDES BRUTAS, e isso e o metodo, nao um descuido</h2>
 *
 * <p>Usar a matriz normalizada apagaria o efeito que este metodo existe para
 * revelar no trabalho: min-max iguala as amplitudes dos tres criterios, e a
 * entropia passaria a medir a forma da distribuicao e nao a dispersao relativa.
 *
 * <h2>Ele COLAPSA o criterio agregado, e isso e um achado da monografia</h2>
 *
 * <p>Medido no censo de 10/11, braco de classe cheia: <b>preco 0,028</b>,
 * distancia 0,781, completude 0,191. No universo sem piso o preco cai para
 * <b>0,005</b>. Meio por cento, num sistema cuja razao de existir e o preco.
 *
 * <p>O mecanismo e o coeficiente de variacao, AO QUADRADO — nao a razao
 * max/min, que era a explicacao anterior e que a medicao refutou (a razao da
 * distancia caiu de 37 para 16,9 entre duas bases e o peso nao se moveu). Para
 * desvios pequenos em relacao a media:
 *
 * <pre>
 *   d_j  ~=  CV_j^2 / (2 * ln m)
 * </pre>
 *
 * <p>Conferido com erro de 1 a 3% em preco e completude. Daí a consequencia
 * estrutural: o custo de uma cesta de nove itens e uma SOMA de nove parcelas, e
 * soma varia relativamente menos que as parcelas (CV de 3% a 8%, contra 38% da
 * distancia, que e medida unica). Ao quadrado, uma razao de 5x entre os CVs
 * vira 25x entre os pesos. <b>A entropia vai penalizar qualquer criterio
 * agregado, sempre</b> — nao e defeito desta base, e estrutural para qualquer
 * sistema cujo criterio principal seja uma soma.
 *
 * <p>Ela e tambem INSTAVEL quanto ao recorte: tirar o piso de completude
 * inverte o criterio dominante de distancia (0,781) para completude (0,729),
 * sem que nenhum dado de preferencia tenha mudado. O CRITIC, no mesmo par de
 * recortes, nao troca a ordem dos criterios.
 */
public final class PesosPorEntropia implements PonderacaoObjetiva {

    @Override
    public String nome() {
        return "Entropia";
    }

    @Override
    public Pesos pesos(MatrizDeDecisao matriz) {
        int m = matriz.alternativas();
        if (m < 2) {
            throw new IllegalArgumentException(
                    "entropia precisa de ao menos 2 alternativas, veio " + m);
        }
        double k = 1.0 / Math.log(m);
        double[] d = new double[Criterio.values().length];
        for (Criterio criterio : Criterio.values()) {
            d[criterio.ordinal()] = divergencia(matriz.bruta(criterio), k);
        }
        return Pesos1.normalizar(d, nome());
    }

    /**
     * {@code 1 - e_j} de uma coluna.
     *
     * <p>Valor zero contribui zero: {@code 0 * ln 0} tende a zero, e o limite e
     * a convencao da propria formulacao. Nao e caso de laboratorio — no universo
     * sem piso, em modo SKU, existem mercados com completude exatamente 0.
     *
     * <p>Valor NEGATIVO nao existe em nenhum dos tres criterios (custo,
     * quilometros e proporcao sao todos nao-negativos) e, se existisse, `p`
     * passaria a ter sinal e a entropia perderia sentido. Recusar e melhor que
     * devolver um numero que parece peso.
     */
    private static double divergencia(double[] coluna, double k) {
        double soma = 0;
        for (double valor : coluna) {
            if (valor < 0) {
                throw new IllegalArgumentException(
                        "entropia nao aceita valor negativo na coluna: " + valor);
            }
            soma += valor;
        }
        if (soma <= 0) {
            // Coluna toda zero: nao ha informacao nenhuma, logo divergencia
            // zero. Dividir por zero daria NaN e o NaN se espalharia pelos
            // tres pesos.
            return 0.0;
        }
        double entropia = 0;
        for (double valor : coluna) {
            double p = valor / soma;
            if (p > 0) {
                entropia -= k * p * Math.log(p);
            }
        }
        return 1.0 - entropia;
    }
}
