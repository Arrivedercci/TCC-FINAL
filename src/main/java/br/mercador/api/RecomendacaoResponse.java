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
            /** 0 a 100, maior e melhor. E o score de custo invertido para exibicao. */
            double nota,
            /** Ja inclui a imputacao dos itens faltantes ao preco mediano regional. */
            BigDecimal custoCestaEstimado,
            double distanciaKm,
            double completude,
            List<Long> itensFaltantes,
            /** O criterio que mais pesou CONTRA este mercado. */
            Criterio criterioQueMaisPesou,
            /** Quanto cada criterio somou ao score. Somam exatamente o score. */
            Map<Criterio, Double> contribuicoes
    ) {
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
                arredondar(avaliacao.nota(), 1),
                candidato.custoCesta().setScale(2, RoundingMode.HALF_UP),
                arredondar(candidato.distanciaKm(), 2),
                arredondar(candidato.completude(), 3),
                candidato.itensFaltantes(),
                avaliacao.criterioDominante(),
                avaliacao.contribuicao());
    }

    private static double arredondar(double valor, int casas) {
        return BigDecimal.valueOf(valor).setScale(casas, RoundingMode.HALF_UP).doubleValue();
    }
}
