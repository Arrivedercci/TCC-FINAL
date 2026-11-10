package br.mercador.recommendation.domain;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

/**
 * O que vale para a consulta inteira, igual em todos os mercados: a mediana de
 * imputacao e o rotulo de cada item.
 *
 * <p>Os mapas sao indexados por {@code id()}, nao pela {@link
 * br.mercador.basket.domain.ChaveDeItem} (ADR-013 4). A chave carrega um
 * {@code Set}, logo a igualdade dela inclui o conjunto aceito, e quem fosse
 * buscar um preco teria de reconstruir o conjunto identico para o {@code get}
 * casar. Ids sao unicos dentro de uma requisicao, entao indexar por
 * {@code String} e correto e elimina a sutileza.
 *
 * @param medianas id do item -> mediana de imputacao. Item AUSENTE do mapa
 *                 significa que nao ha preco em lugar nenhum da base: o
 *                 montador precisa dessa diferenca para tirar o item da conta
 *                 em vez de imputar zero. Nunca use um default aqui.
 * @param rotulos  id do item -> texto para a tela ("Leite UHT integral 1 L").
 */
public record CatalogoDaConsulta(
        Map<String, BigDecimal> medianas,
        Map<String, String> rotulos
) {
    public CatalogoDaConsulta {
        medianas = medianas == null ? Map.of() : Map.copyOf(medianas);
        rotulos = rotulos == null ? Map.of() : Map.copyOf(rotulos);
    }

    public static CatalogoDaConsulta vazio() {
        return new CatalogoDaConsulta(Map.of(), Map.of());
    }

    /** Nulo quando o item nao tem preco em lugar nenhum. */
    public BigDecimal mediana(String id) {
        return medianas.get(id);
    }

    /** O proprio id quando nao ha rotulo: melhor que nulo chegando na tela. */
    public String rotulo(String id) {
        Objects.requireNonNull(id, "id");
        return rotulos.getOrDefault(id, id);
    }
}
