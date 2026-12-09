package br.mercador.recommendation.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * O valor que entra no custo da cesta quando a loja nao vendeu o item
 * (ADR-007, imputacao).
 *
 * <p>A producao usa {@link #MEDIANA}, e so ela: as outras regras existem para a
 * analise de sensibilidade ({@code ExperimentoDeSensibilidade}) poder medir
 * quanto a escolha da mediana muda a recomendacao. Nenhuma propriedade de
 * configuracao troca a regra da producao, de proposito — uma regra de
 * imputacao trocada por YAML mudaria o ranking sem deixar rastro no codigo.
 *
 * <p>Cada regra recebe o menor preco de cada mercado da base para o item (o
 * mesmo conjunto sobre o qual a mediana sempre foi calculada: cada loja pesa
 * uma vez, independentemente de quantas marcas ela venda).
 *
 * <p>Os percentis usam interpolacao linear entre os valores ordenados (o
 * "tipo 7" de Hyndman e Fan, padrao do R e do NumPy). Para o percentil 50 isso
 * e a media dos dois valores centrais, que e a mediana de sempre.
 */
public enum RegraDeImputacao {

    /** Padrao de producao. */
    MEDIANA,
    MEDIA,
    PERCENTIL_25,
    PERCENTIL_75,
    /** A estimativa mais otimista: o item custaria o menor preco da base. */
    MINIMO,
    /** A mais pessimista: o maior preco da base. */
    MAXIMO,
    /**
     * Sem estimativa: o item ausente custa zero. Continua contando como
     * ausente na completude — e o que um comparador que soma so os itens
     * encontrados faria, e mostra por que a imputacao existe.
     */
    ZERO;

    private static final int ESCALA = 10;

    /** O valor de referencia; nulo quando nenhum mercado tem o item. */
    public BigDecimal referencia(List<BigDecimal> menorPrecoPorMercado) {
        Objects.requireNonNull(menorPrecoPorMercado, "menorPrecoPorMercado");
        if (menorPrecoPorMercado.isEmpty()) {
            return null;
        }
        List<BigDecimal> v = new ArrayList<>(menorPrecoPorMercado);
        v.sort(null);
        return switch (this) {
            case MEDIANA -> quantil(v, new BigDecimal("0.5"));
            case MEDIA -> v.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(v.size()), ESCALA, RoundingMode.HALF_UP);
            case PERCENTIL_25 -> quantil(v, new BigDecimal("0.25"));
            case PERCENTIL_75 -> quantil(v, new BigDecimal("0.75"));
            case MINIMO -> v.get(0);
            case MAXIMO -> v.get(v.size() - 1);
            case ZERO -> BigDecimal.ZERO;
        };
    }

    /** Interpolacao linear entre os valores ordenados (tipo 7). */
    private static BigDecimal quantil(List<BigDecimal> ordenados, BigDecimal q) {
        BigDecimal h = q.multiply(BigDecimal.valueOf(ordenados.size() - 1L));
        int abaixo = h.setScale(0, RoundingMode.FLOOR).intValueExact();
        BigDecimal fracao = h.subtract(BigDecimal.valueOf(abaixo));
        BigDecimal base = ordenados.get(abaixo);
        if (fracao.signum() == 0 || abaixo + 1 >= ordenados.size()) {
            return base;
        }
        BigDecimal passo = ordenados.get(abaixo + 1).subtract(base);
        return base.add(fracao.multiply(passo)).setScale(ESCALA, RoundingMode.HALF_UP)
                .stripTrailingZeros();
    }
}
