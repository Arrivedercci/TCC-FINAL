package br.mercador.recommendation.domain;

/**
 * CRITIC — CRiteria Importance Through Intercriteria Correlation.
 *
 * <p>Diakoulaki, Mavrotas &amp; Papayannakis (1995), <i>Computers &amp;
 * Operations Research</i> 22(7), 763–770.
 *
 * <pre>
 *   C_j = sigma_j * sum_k (1 - r_jk)
 *   w_j = C_j / sum_j C_j
 * </pre>
 *
 * <p>A ideia: um criterio pesa pela sua dispersao VEZES o quanto ele conflita
 * com os demais. Criterio muito correlacionado com outro carrega informacao
 * redundante e deve pesar menos.
 *
 * <h2>A direcao comum e obrigatoria aqui, e so aqui</h2>
 *
 * <p>Este e o unico dos tres metodos sensivel a convencao de direcao, porque e
 * o unico que usa correlacao. {@link MatrizDeDecisao#normalizada} leva os tres
 * criterios a direcao de custo, que e a forma canonica de Diakoulaki et al. e
 * tambem a do ADR-007. Com cada coluna na sua direcao natural o peso do preco
 * iria de 0,210 para 0,287 — um terco de diferenca no criterio central do
 * trabalho.
 *
 * <h2>O termo de conflito passou a fazer trabalho, e o motivo e substantivo</h2>
 *
 * <p>Na base de 22/09, em modo SKU, as correlacoes eram quase nulas e o CRITIC
 * praticamente coincidia com o desvio-padrao puro. Na base de 10/11 a
 * correlacao entre custo e completude <b>cresce com a tolerancia de
 * substituicao</b>: −0,35 no braco SKU, −0,61 com duas marcas, <b>−0,68</b> na
 * classe cheia.
 *
 * <p>Nao e artefato. Os mercados que ficam completos quando se permite trocar
 * de marca sao os atacarejos, que sao os mais baratos — permitir substituicao
 * ACOPLA os dois criterios. Num mundo em que se pode trocar de marca, "barato"
 * e "completo" deixam de ser independentes, e um metodo que mede conflito
 * captura isso. E o caso mais favoravel ao CRITIC que este trabalho tem.
 *
 * <p>E ele e o unico ESTAVEL entre os dois recortes medidos: do piso para o
 * universo muda no maximo 0,033 e nao troca a ordem dos criterios, enquanto a
 * entropia inverte o dominante. Esse contraste vale mais que qualquer dos dois
 * vetores isolados: mostra que "objetivo" nao implica "estavel".
 */
public final class PesosPorCritic implements PonderacaoObjetiva {

    @Override
    public String nome() {
        return "CRITIC";
    }

    @Override
    public Pesos pesos(MatrizDeDecisao matriz) {
        Criterio[] criterios = Criterio.values();
        int n = criterios.length;

        double[][] colunas = new double[n][];
        double[] sigma = new double[n];
        for (int j = 0; j < n; j++) {
            colunas[j] = matriz.normalizada(criterios[j]);
            sigma[j] = Estatistica.desvioAmostral(colunas[j]);
        }

        double[] c = new double[n];
        for (int j = 0; j < n; j++) {
            double conflito = 0;
            for (int k = 0; k < n; k++) {
                // k == j entra com (1 - 1) = 0 e nao precisa de caso especial:
                // a correlacao de uma coluna com ela mesma e 1 por definicao.
                conflito += 1.0 - Estatistica.pearson(colunas[j], colunas[k]);
            }
            c[j] = sigma[j] * conflito;
        }
        return Pesos1.normalizar(c, nome());
    }

    /** As tres correlacoes, para o artefato do experimento reportar. */
    public double correlacao(MatrizDeDecisao matriz, Criterio a, Criterio b) {
        return Estatistica.pearson(matriz.normalizada(a), matriz.normalizada(b));
    }
}
