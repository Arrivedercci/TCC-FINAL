package br.mercador.recommendation.domain;

/**
 * Pesos proporcionais ao desvio-padrao da coluna normalizada.
 *
 * <pre>
 *   w_j = sigma_j / sum_j sigma_j
 * </pre>
 *
 * <p>E o caso degenerado do {@link PesosPorCritic}: o CRITIC e isto vezes o
 * termo de conflito. Esta no trabalho justamente para que a diferenca entre os
 * dois seja visivel — ela mede quanto o termo de conflito esta fazendo.
 *
 * <p>Medido no censo de 10/11, braco de classe cheia: preco 0,254, distancia
 * 0,306, completude 0,440. O CRITIC sobre a mesma matriz da 0,210/0,403/0,386,
 * ou seja, move o preco em 17% — porque o preco carrega informacao que a
 * completude ja carrega (r = −0,68 na direcao natural).
 *
 * <p><b>Nao depende da convencao de direcao</b>, ao contrario do CRITIC:
 * inverter uma coluna nao muda o desvio-padrao dela. E o unico dos tres metodos
 * imune a essa escolha.
 *
 * <p>Desvio-padrao AMOSTRAL (n−1). Os mercados da consulta sao uma amostra da
 * regiao, nao a populacao — e e a mesma convencao da medicao de referencia da
 * metodologia, logo trocar por n faria os numeros divergirem do documento sem
 * nenhum ganho.
 */
public final class PesosPorDesvioPadrao implements PonderacaoObjetiva {

    @Override
    public String nome() {
        return "Desvio-padrao";
    }

    @Override
    public Pesos pesos(MatrizDeDecisao matriz) {
        double[] sigma = new double[Criterio.values().length];
        for (Criterio criterio : Criterio.values()) {
            sigma[criterio.ordinal()] = Estatistica.desvioAmostral(
                    matriz.normalizada(criterio));
        }
        return Pesos1.normalizar(sigma, nome());
    }
}
