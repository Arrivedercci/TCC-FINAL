package br.mercador.recommendation.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Um mercado ja avaliado contra a lista de compras, pronto para pontuacao.
 *
 * @param custoCesta  custo total da cesta JA COM IMPUTACAO dos itens faltantes
 *                    ao preco mediano regional (ADR-007). Sem a imputacao,
 *                    um mercado incompleto parece mais barato so por nao ter
 *                    o que cobrar.
 * @param distanciaKm distancia ao usuario. Deve ser distancia de ROTA quando
 *                    disponivel (ADR-009) - a linha reta e invalida em
 *                    Salvador por causa da Baia de Todos os Santos.
 * @param completude  fracao dos itens da lista disponiveis no mercado, em [0,1].
 */
public record CandidatoMercado(
        String cnpj,
        String nome,
        BigDecimal custoCesta,
        double distanciaKm,
        double completude,
        List<Long> itensFaltantes
) {
    public CandidatoMercado {
        Objects.requireNonNull(cnpj, "cnpj");
        Objects.requireNonNull(nome, "nome");
        Objects.requireNonNull(custoCesta, "custoCesta");
        itensFaltantes = itensFaltantes == null ? List.of() : List.copyOf(itensFaltantes);

        if (custoCesta.signum() < 0) {
            throw new IllegalArgumentException("custoCesta nao pode ser negativo: " + custoCesta);
        }
        if (distanciaKm < 0 || !Double.isFinite(distanciaKm)) {
            throw new IllegalArgumentException("distanciaKm invalida: " + distanciaKm);
        }
        if (completude < 0 || completude > 1 || !Double.isFinite(completude)) {
            throw new IllegalArgumentException("completude deve estar em [0,1]: " + completude);
        }
    }
}
