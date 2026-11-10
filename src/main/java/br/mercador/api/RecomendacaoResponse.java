package br.mercador.api;

import br.mercador.basket.domain.ChaveDeItem;
import br.mercador.recommendation.application.ResultadoRecomendacao;
import br.mercador.recommendation.domain.Avaliacao;
import br.mercador.recommendation.domain.Criterio;
import br.mercador.recommendation.domain.ItemDaCesta;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

public record RecomendacaoResponse(
        Situacao situacao,
        String estrategia,
        Map<String, Double> pesos,
        int candidatosEncontrados,
        int eliminadosPeloPiso,
        List<MercadoRecomendado> mercados
) {
    /**
     * Um resultado vazio tem duas causas bem diferentes, e a interface precisa
     * saber qual - numa o usuario aumenta o raio, na outra afrouxa a exigencia
     * de completude.
     */
    public enum Situacao {
        OK,
        SEM_MERCADOS_NO_RAIO,
        NENHUM_ATINGE_COMPLETUDE_MINIMA
    }

    public record MercadoRecomendado(
            String cnpj,
            String nome,
            /** Como esta gravado no estabelecimento; pode ser nulo. */
            String bairro,
            /** 0 a 100, maior e melhor. E o score de custo invertido para exibicao. */
            double nota,
            /** Ja inclui a imputacao dos itens faltantes ao preco mediano regional. */
            BigDecimal custoCestaEstimado,
            double distanciaKm,
            double completude,
            /**
             * Os GTINs que este mercado nao vende, cobrados pela mediana.
             *
             * <p>CAMPO LEGADO, mantido com o tipo que sempre teve. A ADR-013 5
             * previa troca-lo por {@code List<String>} de chaveId "assim o
             * consultar-recomendacao.ps1 e o app Flutter atual continuam
             * funcionando" — e isso esta errado: o app faz
             * {@code (gtin as num).toInt()} em cada elemento, logo uma lista de
             * texto o derrubaria em toda consulta. Ficou numerico.
             *
             * <p>So entra item cuja chave e um SKU, porque classe nao tem GTIN.
             * Em modo SKU, que e o unico que os clientes atuais usam, isto e
             * byte a byte o que era antes. Para a lista completa, inclusive
             * classes, use {@code itensFaltantesIds}.
             */
            List<Long> itensFaltantes,
            /** Todos os faltantes por chaveId: GTIN em texto, ou slug da classe. */
            List<String> itensFaltantesIds,
            /** A conta item a item: de onde veio o total. */
            List<ItemDaCestaResponse> itens,
            /** O criterio que mais pesou CONTRA este mercado. */
            Criterio criterioQueMaisPesou,
            /** Quanto cada criterio somou ao score. Somam exatamente o score. */
            Map<Criterio, Double> contribuicoes
    ) {
    }

    /**
     * Uma linha da cesta.
     *
     * <p>{@code precoUnitario} e {@code subtotal} vem nulos quando nao ha preco
     * do item em lugar nenhum da base — nem no mercado, nem na mediana
     * regional. Esse item nao entra no custo nem na completude, e o cliente
     * precisa poder dizer isso em vez de simplesmente omiti-lo.
     *
     * <p>{@code precoUnitario × quantidade = subtotal} vale exatamente: o preco
     * ja vem arredondado a dois decimais da origem. E a soma dos subtotais e o
     * {@code custoCestaEstimado}. As duas contas fecham na tela.
     *
     * <p>O gtin vai como numero e nao como String, ao contrario de
     * {@code ProdutoResponse}: nesta mesma resposta {@code itensFaltantes} ja e
     * uma lista de numeros, e duas convencoes no mesmo corpo confundiriam mais
     * do que a precisao ganha — GTIN-13 e DUN-14 cabem em 2^53 com folga.
     */
    public record ItemDaCestaResponse(
            /**
             * O GTIN desta linha.
             *
             * <p>Em modo SKU e sempre o GTIN pedido, inclusive quando o item foi
             * imputado — ali o conjunto aceito tem um elemento, logo nao ha
             * ambiguidade, e e isso que mantem o app atual funcionando sem
             * mudanca. Em modo classe e a marca escolhida, e vem NULO quando o
             * item foi imputado: nao houve escolha, e preencher diria que o
             * mercado vende algo que ele nao vende.
             */
            Long gtin,
            /** Identidade do item na requisicao: GTIN em texto, ou slug da classe. */
            String chaveId,
            /** "Leite UHT integral 1 L", ou a descricao canonica do GTIN. */
            String rotulo,
            /** A marca contada NESTE mercado. Nula quando imputado (ADR-013 4.2). */
            String marcaEscolhida,
            int quantidade,
            BigDecimal precoUnitario,
            BigDecimal subtotal,
            boolean imputado,
            boolean semReferencia,
            /** LOCAL, IMPUTADO ou SEM_REFERENCIA. */
            ItemDaCesta.Origem origem
    ) {
        static ItemDaCestaResponse de(ItemDaCesta item) {
            return new ItemDaCestaResponse(
                    gtinExibido(item),
                    item.chaveId(),
                    item.rotulo(),
                    item.marcaEscolhida(),
                    item.quantidade(),
                    item.precoUnitario(),
                    item.subtotal(),
                    item.imputado(),
                    item.semReferencia(),
                    item.origem());
        }

        /**
         * Em modo SKU o GTIN e conhecido mesmo sem oferta local; em modo classe,
         * so quando houve marca vencedora.
         */
        private static Long gtinExibido(ItemDaCesta item) {
            if (item.chave() instanceof ChaveDeItem.Sku sku) {
                return sku.gtin();
            }
            return item.gtinEscolhido();
        }
    }

    public static RecomendacaoResponse de(ResultadoRecomendacao resultado) {
        Situacao situacao;
        if (resultado.nenhumMercadoPorPerto()) {
            situacao = Situacao.SEM_MERCADOS_NO_RAIO;
        } else if (resultado.todosReprovadosNaCompletude()) {
            situacao = Situacao.NENHUM_ATINGE_COMPLETUDE_MINIMA;
        } else {
            situacao = Situacao.OK;
        }

        return new RecomendacaoResponse(
                situacao,
                resultado.estrategia(),
                Map.of("preco", resultado.pesos().preco(),
                        "distancia", resultado.pesos().distancia(),
                        "completude", resultado.pesos().completude()),
                resultado.candidatosEncontrados(),
                resultado.eliminadosPeloPiso(),
                resultado.ranking().stream().map(RecomendacaoResponse::mercado).toList());
    }

    private static MercadoRecomendado mercado(Avaliacao avaliacao) {
        var candidato = avaliacao.mercado();
        return new MercadoRecomendado(
                candidato.cnpj(),
                candidato.nome(),
                candidato.bairro(),
                arredondar(avaliacao.nota(), 1),
                candidato.custoCesta().setScale(2, RoundingMode.HALF_UP),
                arredondar(candidato.distanciaKm(), 2),
                arredondar(candidato.completude(), 3),
                gtinsFaltantes(candidato),
                candidato.itensFaltantes(),
                candidato.itens().stream().map(ItemDaCestaResponse::de).toList(),
                avaliacao.criterioDominante(),
                avaliacao.contribuicao());
    }

    /**
     * Os faltantes que tem GTIN. Classe imputada nao entra: ela nao tem um
     * GTIN para informar, e inventar um seria dizer qual marca o mercado
     * deixou de vender quando nenhuma marca aceita estava la.
     */
    private static List<Long> gtinsFaltantes(
            br.mercador.recommendation.domain.CandidatoMercado candidato) {
        return candidato.itens().stream()
                .filter(ItemDaCesta::imputado)
                .filter(i -> i.chave() instanceof ChaveDeItem.Sku)
                .map(i -> ((ChaveDeItem.Sku) i.chave()).gtin())
                .toList();
    }

    private static double arredondar(double valor, int casas) {
        return BigDecimal.valueOf(valor).setScale(casas, RoundingMode.HALF_UP).doubleValue();
    }
}
