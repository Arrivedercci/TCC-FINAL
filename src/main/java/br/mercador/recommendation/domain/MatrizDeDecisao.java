package br.mercador.recommendation.domain;

import java.util.List;
import java.util.Objects;

/**
 * A matriz de decisao de uma consulta, nas duas formas que os metodos de
 * ponderacao objetiva precisam (pesos-metodologia.md 3).
 *
 * <p>Ela existe porque a normalizacao estava DENTRO do {@link WeightedScoring},
 * e os calculadores de peso precisam dela ANTES da agregacao. Extrair foi a
 * unica mudanca estrutural que o modulo objetivo exigiu.
 *
 * <h2>Duas formas, e a diferenca nao e detalhe</h2>
 *
 * <ul>
 *   <li>{@link #bruta(Criterio)} — as MAGNITUDES, na direcao natural de cada
 *       criterio (reais, quilometros, proporcao). E sobre ela que a entropia de
 *       Shannon opera, por definicao do metodo;</li>
 *   <li>{@link #normalizada(Criterio)} — min-max em [0,1], com todos os
 *       criterios levados a MESMA direcao (custo). E sobre ela que o CRITIC e o
 *       desvio-padrao operam.</li>
 * </ul>
 *
 * <p>Usar a forma errada nao da erro: da outro numero. A entropia sobre a
 * matriz normalizada perderia exatamente o efeito que ela existe para revelar
 * — o colapso de um criterio agregado —, porque min-max iguala as amplitudes.
 * E o CRITIC sobre a matriz bruta mediria correlacao entre colunas de unidades
 * diferentes, o que nao e errado em Pearson mas torna o desvio-padrao
 * incomparavel entre criterios.
 *
 * <h2>A direcao comum, e por que ela e obrigatoria no CRITIC</h2>
 *
 * <p>Na forma normalizada os tres criterios viram CUSTO: preco e distancia
 * diretos, completude invertida (1 − norm). E a forma canonica do ADR-007, e e
 * tambem a de Diakoulaki et al. — a correlacao so significa "informacao
 * redundante" se as colunas apontarem para o mesmo lado. Medido no censo de
 * 10/11, a convencao vale um terco do peso do preco no CRITIC (0,210 na
 * canonica contra 0,287 com cada coluna na direcao natural), e a revisao 2 da
 * metodologia nao a declarava.
 *
 * <h2>O aparo de outliers e OPCIONAL, e o padrao e nao aparar</h2>
 *
 * <p>{@link WeightedScoring} apara no percentil 0,95 antes de normalizar,
 * porque um mercado absurdamente caro comprimiria todos os outros perto de
 * zero no SCORE. Para medir dispersao a conta e outra: se o peso objetivo
 * dependesse do percentil de aparo, mexer num botao de tratamento de outlier
 * mudaria o peso — e entao ele nao estaria sendo extraido do dado, estaria
 * sendo extraido de uma escolha de configuracao. Isso derruba o argumento
 * inteiro da familia objetiva.
 *
 * <p>Medido no braco de classe cheia de 10/11 (54 alternativas, 2 valores
 * aparados em custo e 2 em distancia): CRITIC da preco 0,210 sem aparo e 0,225
 * com aparo p95. A diferenca e pequena e nao e zero, entao a escolha fica
 * declarada e o parametro fica exposto.
 */
public final class MatrizDeDecisao {

    /** Aparo desativado: o padrao para medir dispersao. */
    public static final double SEM_APARO = 1.0;

    private final int alternativas;
    private final double[] custoBruto;
    private final double[] distanciaBruta;
    private final double[] completudeBruta;
    private final double[] custoNorm;
    private final double[] distanciaNorm;
    private final double[] completudeNorm;
    private final double percentilDeAparo;

    private MatrizDeDecisao(double[] custo, double[] distancia, double[] completude,
                            double percentilDeAparo) {
        this.alternativas = custo.length;
        this.custoBruto = custo;
        this.distanciaBruta = distancia;
        this.completudeBruta = completude;
        this.percentilDeAparo = percentilDeAparo;
        this.custoNorm = Normalizador.minMax(
                Normalizador.apararPorPercentil(custo, percentilDeAparo));
        this.distanciaNorm = Normalizador.minMax(
                Normalizador.apararPorPercentil(distancia, percentilDeAparo));
        double[] beneficio = Normalizador.minMax(
                Normalizador.apararPorPercentil(completude, percentilDeAparo));
        this.completudeNorm = new double[beneficio.length];
        for (int i = 0; i < beneficio.length; i++) {
            // A inversao que leva a completude a direcao de custo.
            this.completudeNorm[i] = 1.0 - beneficio[i];
        }
    }

    /** Sem aparo de outliers, que e o padrao para medir dispersao. */
    public static MatrizDeDecisao de(List<CandidatoMercado> candidatos) {
        return de(candidatos, SEM_APARO);
    }

    public static MatrizDeDecisao de(List<CandidatoMercado> candidatos,
                                     double percentilDeAparo) {
        Objects.requireNonNull(candidatos, "candidatos");
        if (candidatos.isEmpty()) {
            throw new IllegalArgumentException(
                    "matriz de decisao vazia: nao ha dispersao a medir");
        }
        double[] custo = candidatos.stream()
                .mapToDouble(c -> c.custoCesta().doubleValue()).toArray();
        double[] distancia = candidatos.stream()
                .mapToDouble(CandidatoMercado::distanciaKm).toArray();
        double[] completude = candidatos.stream()
                .mapToDouble(CandidatoMercado::completude).toArray();
        return new MatrizDeDecisao(custo, distancia, completude, percentilDeAparo);
    }

    /** Construtor direto, para teste e para reproduzir um CSV ja medido. */
    public static MatrizDeDecisao dasColunas(double[] custo, double[] distancia,
                                             double[] completude) {
        return dasColunas(custo, distancia, completude, SEM_APARO);
    }

    public static MatrizDeDecisao dasColunas(double[] custo, double[] distancia,
                                             double[] completude,
                                             double percentilDeAparo) {
        if (custo.length != distancia.length || custo.length != completude.length) {
            throw new IllegalArgumentException(
                    "as tres colunas tem de ter o mesmo numero de alternativas: %d, %d, %d"
                            .formatted(custo.length, distancia.length, completude.length));
        }
        if (custo.length == 0) {
            throw new IllegalArgumentException(
                    "matriz de decisao vazia: nao ha dispersao a medir");
        }
        return new MatrizDeDecisao(custo.clone(), distancia.clone(), completude.clone(),
                percentilDeAparo);
    }

    public int alternativas() {
        return alternativas;
    }

    public double percentilDeAparo() {
        return percentilDeAparo;
    }

    /** As magnitudes, na direcao natural. Para a entropia de Shannon. */
    public double[] bruta(Criterio criterio) {
        return switch (criterio) {
            case PRECO -> custoBruto.clone();
            case DISTANCIA -> distanciaBruta.clone();
            case COMPLETUDE -> completudeBruta.clone();
        };
    }

    /** Min-max em [0,1], todos como custo. Para o CRITIC e o desvio-padrao. */
    public double[] normalizada(Criterio criterio) {
        return switch (criterio) {
            case PRECO -> custoNorm.clone();
            case DISTANCIA -> distanciaNorm.clone();
            case COMPLETUDE -> completudeNorm.clone();
        };
    }
}
