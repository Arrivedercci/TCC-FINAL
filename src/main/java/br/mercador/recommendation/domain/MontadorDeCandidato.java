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
 * preco mediano, a pergunta respondida passa a ser "quanto eu gastaria no
 * total, comprando o que falta em outro lugar" - que e comparavel.
 *
 * <p>Item que nao tem preco nem no mercado nem na mediana nao e comparavel em
 * lugar nenhum: sai do numerador E do denominador da completude, para nao
 * penalizar um mercado por uma lacuna da base.
 *
 * <h2>O corpo deste laco NAO ramifica por modo</h2>
 *
 * <p>E o critério de aceite da ADR-013 4, e ele e cumprido por construcao: aqui
 * nao aparece {@code Sku}, nao aparece {@code Classe}, nao aparece
 * {@code instanceof} nem {@code switch} sobre a chave. O que chega e uma
 * {@link OfertaLocal} por item, ja resolvida — quem disputou as marcas aceitas
 * e escolheu a mais barata foi o {@code DISTINCT ON} do leitor de precos,
 * DEPOIS do filtro de idade (ADR-013 3.1). No modo SKU a disputa tem um
 * participante so e a forma que chega aqui e a mesma.
 *
 * <p>Se um dia este metodo precisar saber qual dos dois modos esta rodando, a
 * abstracao da chave quebrou e o lugar de consertar e o leitor, nao aqui.
 */
public final class MontadorDeCandidato {

    private MontadorDeCandidato() {
    }

    /**
     * @param ofertasDoMercado id do item -> marca vencedora NESTE mercado.
     *                         Ausente significa "nenhuma marca aceita aqui".
     * @param catalogo         medianas e rotulos, iguais para todos os mercados.
     */
    public static CandidatoMercado montar(
            String cnpj,
            String nome,
            String bairro,
            double distanciaKm,
            List<ItemDaLista> lista,
            Map<String, OfertaLocal> ofertasDoMercado,
            CatalogoDaConsulta catalogo) {

        List<ItemDaCesta> itens = new ArrayList<>(lista.size());

        for (ItemDaLista item : lista) {
            String id = item.id();
            String rotulo = catalogo.rotulo(id);
            BigDecimal quantidade = BigDecimal.valueOf(item.quantidade());

            OfertaLocal oferta = ofertasDoMercado.get(id);
            if (oferta != null) {
                BigDecimal unitario = arredondar(oferta.valor());
                itens.add(new ItemDaCesta(
                        item.chave(), rotulo, oferta.gtin(), oferta.marca(),
                        item.quantidade(), unitario, unitario.multiply(quantidade),
                        ItemDaCesta.Origem.LOCAL));
                continue;
            }

            BigDecimal mediana = catalogo.mediana(id);
            if (mediana == null) {
                // Sem referencia em lugar nenhum: fora do custo e fora da
                // completude. Entra na lista mesmo assim, para a tela poder
                // dizer que o item existe e por que nao tem preco.
                itens.add(new ItemDaCesta(
                        item.chave(), rotulo, null, null, item.quantidade(),
                        null, null, ItemDaCesta.Origem.SEM_REFERENCIA));
                continue;
            }

            BigDecimal unitario = arredondar(mediana);
            itens.add(new ItemDaCesta(
                    item.chave(), rotulo, null, null, item.quantidade(),
                    unitario, unitario.multiply(quantidade),
                    ItemDaCesta.Origem.IMPUTADO));
        }

        // O custo e a completude saem da lista, nao de contadores paralelos: e
        // o que garante que a tabela da tela e o total sejam a mesma conta.
        return CandidatoMercado.dosItens(cnpj, nome, bairro, distanciaKm, itens);
    }

    /**
     * O preco unitario e arredondado ANTES de multiplicar.
     *
     * <p>Nao e detalhe: a mediana pode ter tres casas, e arredondar so na
     * exibicao faria "preco x quantidade" nao bater com o subtotal na propria
     * linha da tabela. Assim valem as duas propriedades que o usuario confere
     * no olho — cada linha fecha, e a coluna fecha com o total. Custa centavos
     * de exatidao que ninguem ve.
     */
    private static BigDecimal arredondar(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP);
    }
}
