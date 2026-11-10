package br.mercador.recommendation.application;

import br.mercador.basket.domain.ItemDaLista;
import br.mercador.recommendation.domain.Pesos;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Uma consulta de recomendacao.
 *
 * <p>{@code pesos} nulo significa "use o padrao do sistema". Deixar o usuario
 * mexer nos pesos nao e so recurso de interface: e a resposta pratica a critica
 * de que os pesos do modelo sao arbitrarios (ADR-007).
 *
 * @param rotulos id do item -> texto para a tela, vindo do
 *                {@link br.mercador.basket.application.ResolvedorDeItens}, que
 *                ja tinha o rotulo da classe na mao quando a resolveu. Buscar
 *                de novo mais adiante custaria consultas e abriria espaco para
 *                os dois caminhos divergirem. Vazio e valido: o montador cai no
 *                proprio id.
 */
public record PedidoDeRecomendacao(
        List<ItemDaLista> itens,
        double latitude,
        double longitude,
        Double raioKm,
        Integer municipioIbge,
        Pesos pesos,
        Map<String, String> rotulos
) {
    public PedidoDeRecomendacao {
        Objects.requireNonNull(itens, "itens");
        if (itens.isEmpty()) {
            throw new IllegalArgumentException("a lista de compras nao pode ser vazia");
        }
        itens = List.copyOf(itens);
        rotulos = rotulos == null ? Map.of() : Map.copyOf(rotulos);
    }

    /** Sem rotulos: para quem nao vai exibir a cesta, como os testes do motor. */
    public PedidoDeRecomendacao(List<ItemDaLista> itens, double latitude, double longitude,
                                Double raioKm, Integer municipioIbge, Pesos pesos) {
        this(itens, latitude, longitude, raioKm, municipioIbge, pesos, Map.of());
    }
}
