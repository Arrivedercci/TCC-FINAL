package br.mercador.api;

import br.mercador.recommendation.application.ResultadoRecomendacao;
import br.mercador.recommendation.domain.Avaliacao;
import br.mercador.recommendation.domain.Criterio;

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
            List<Long> itensFaltantes,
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
            long gtin,
            int quantidade,
            BigDecimal precoUnitario,
            BigDecimal subtotal,
            boolean imputado,
            boolean semReferencia
    ) {
        static ItemDaCestaResponse de(br.mercador.recommendation.domain.ItemDaCesta item) {
            return new ItemDaCestaResponse(
                    item.gtin(),
                    item.quantidade(),
                    item.precoUnitario(),
                    item.subtotal(),
                    item.imputado(),
                    item.semReferencia());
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
                candidato.itensFaltantes(),
                candidato.itens().stream().map(ItemDaCestaResponse::de).toList(),
                avaliacao.criterioDominante(),
                avaliacao.contribuicao());
    }

    private static double arredondar(double valor, int casas) {
        return BigDecimal.valueOf(valor).setScale(casas, RoundingMode.HALF_UP).doubleValue();
    }
}
