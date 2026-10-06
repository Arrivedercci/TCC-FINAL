package br.mercador.recommendation.domain;

import br.mercador.basket.domain.ItemDaLista;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Monta um {@link CandidatoMercado} aplicando a IMPUTACAO de itens faltantes
 * (ADR-007).
 *
 * <p>Sem imputacao, comparar {@code soma(precos)} entre mercados com
 * completudes diferentes e invalido: um mercado que tem 3 de 10 itens sai como
 * o mais barato simplesmente por nao ter o que cobrar. Cobrando o faltante ao
 * preco mediano regional, a pergunta respondida passa a ser "quanto eu gastaria
 * no total, comprando o que falta em outro lugar" - que e comparavel.
 *
 * <p>Item que nao tem preco nem no mercado nem mediana regional nao e
 * comparavel em lugar nenhum: sai do numerador E do denominador da completude,
 * para nao penalizar um mercado por uma lacuna da base.
 */
public final class MontadorDeCandidato {

    private MontadorDeCandidato() {
    }

    public static CandidatoMercado montar(
            String cnpj,
            String nome,
            double distanciaKm,
            List<ItemDaLista> lista,
            Map<Long, BigDecimal> precosDoMercado,
            Map<Long, BigDecimal> medianasRegionais) {

        BigDecimal custo = BigDecimal.ZERO;
        List<Long> faltantes = new ArrayList<>();
        int comparaveis = 0;
        int encontrados = 0;

        for (ItemDaLista item : lista) {
            BigDecimal quantidade = BigDecimal.valueOf(item.quantidade());
            BigDecimal precoLocal = precosDoMercado.get(item.gtin());

            if (precoLocal != null) {
                custo = custo.add(precoLocal.multiply(quantidade));
                comparaveis++;
                encontrados++;
                continue;
            }

            BigDecimal mediana = medianasRegionais.get(item.gtin());
            if (mediana == null) {
                continue; // sem referencia em lugar nenhum: ignorado
            }
            custo = custo.add(mediana.multiply(quantidade));
            faltantes.add(item.gtin());
            comparaveis++;
        }

        double completude = comparaveis == 0 ? 0.0 : (double) encontrados / comparaveis;

        return new CandidatoMercado(
                cnpj,
                nome,
                custo.setScale(2, RoundingMode.HALF_UP),
                distanciaKm,
                completude,
                faltantes);
    }
}
