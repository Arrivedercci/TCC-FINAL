package br.mercador.recommendation.application;

import br.mercador.basket.domain.ItemDaLista;
import br.mercador.recommendation.domain.Pesos;

import java.util.List;
import java.util.Objects;

/**
 * Uma consulta de recomendacao.
 *
 * <p>{@code pesos} nulo significa "use o padrao do sistema". Deixar o usuario
 * mexer nos pesos nao e so recurso de interface: e a resposta pratica a critica
 * de que os pesos do modelo sao arbitrarios (ADR-007).
 */
public record PedidoDeRecomendacao(
        List<ItemDaLista> itens,
        double latitude,
        double longitude,
        Double raioKm,
        Integer municipioIbge,
        Pesos pesos
) {
    public PedidoDeRecomendacao {
        Objects.requireNonNull(itens, "itens");
        if (itens.isEmpty()) {
            throw new IllegalArgumentException("a lista de compras nao pode ser vazia");
        }
        itens = List.copyOf(itens);
    }
}
