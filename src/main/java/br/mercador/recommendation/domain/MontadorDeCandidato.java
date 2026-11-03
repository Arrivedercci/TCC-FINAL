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
            String bairro,
            double distanciaKm,
            List<ItemDaLista> lista,
            Map<Long, BigDecimal> precosDoMercado,
            Map<Long, BigDecimal> medianasRegionais) {

        BigDecimal custo = BigDecimal.ZERO;
        List<ItemDaCesta> itens = new ArrayList<>(lista.size());
        int comparaveis = 0;
        int encontrados = 0;

        for (ItemDaLista item : lista) {
            BigDecimal quantidade = BigDecimal.valueOf(item.quantidade());
            BigDecimal precoLocal = precosDoMercado.get(item.gtin());

            if (precoLocal != null) {
                BigDecimal unitario = arredondar(precoLocal);
                BigDecimal subtotal = unitario.multiply(quantidade);
                custo = custo.add(subtotal);
                itens.add(new ItemDaCesta(
                        item.gtin(), item.quantidade(), unitario, subtotal, false));
                comparaveis++;
                encontrados++;
                continue;
            }

            BigDecimal mediana = medianasRegionais.get(item.gtin());
            if (mediana == null) {
                // Sem referencia em lugar nenhum: fora do custo e fora da
                // completude. Entra na lista mesmo assim, com preco nulo, para
                // a tela poder dizer que ele existe e por que nao tem preco.
                itens.add(new ItemDaCesta(
                        item.gtin(), item.quantidade(), null, null, false));
                continue;
            }

            BigDecimal unitario = arredondar(mediana);
            BigDecimal subtotal = unitario.multiply(quantidade);
            custo = custo.add(subtotal);
            itens.add(new ItemDaCesta(
                    item.gtin(), item.quantidade(), unitario, subtotal, true));
            comparaveis++;
        }

        double completude = comparaveis == 0 ? 0.0 : (double) encontrados / comparaveis;

        // O preco unitario e arredondado ANTES de multiplicar, e o custo e a
        // soma dos subtotais. Nao e detalhe: a mediana regional pode ter tres
        // casas, e arredondar so na exibicao faria "preco x quantidade" nao
        // bater com o subtotal na propria linha da tabela. Assim valem as duas
        // propriedades que o usuario confere no olho — cada linha fecha, e a
        // coluna fecha com o total. Custa centavos de exatidao que ninguem ve.
        return new CandidatoMercado(
                cnpj,
                nome,
                bairro,
                custo.setScale(2, RoundingMode.HALF_UP),
                distanciaKm,
                completude,
                itens);
    }

    private static BigDecimal arredondar(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP);
    }
}
