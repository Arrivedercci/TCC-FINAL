package br.mercador.basket.domain;

import java.util.Set;

/**
 * O que um item da lista referencia: um SKU ou uma classe de produto.
 *
 * <p>Selado e nao nulavel: o modo fica no TIPO, nao num campo opcional que cada
 * consumidor teria de lembrar de checar. E o caso de um elemento — um SKU — nao
 * e um modo diferente, e o limite do outro: {@code Sku} devolve
 * {@code gtinsAceitos()} com um GTIN so, e por isso o resto do sistema nao
 * precisa saber qual dos dois chegou.
 *
 * <p>Essa e a abstracao inteira. {@link br.mercador.recommendation.domain.MontadorDeCandidato}
 * nao ramifica por modo: imputacao, completude e faltantes sao o mesmo
 * algoritmo, e so muda quem preenche o mapa de precos (ADR-013 4). Se o corpo
 * do montador acabar diferente entre os dois modos, a abstracao esta errada.
 */
public sealed interface ChaveDeItem {

    /** Identidade estavel: chave de mapa, e id na API. */
    String id();

    /** GTINs que atendem este item. Um, no SKU; o conjunto aceito, na classe. */
    Set<Long> gtinsAceitos();

    record Sku(long gtin) implements ChaveDeItem {
        public Sku {
            if (gtin <= 0) {
                throw new IllegalArgumentException("gtin invalido: " + gtin);
            }
        }

        @Override
        public String id() {
            return Long.toString(gtin);
        }

        @Override
        public Set<Long> gtinsAceitos() {
            return Set.of(gtin);
        }
    }

    /**
     * Uma classe com o subconjunto de marcas que o usuario aceita.
     *
     * @param gtinsAceitos sempre explicito. Nao existe conjunto vazio
     *                     significando "todos": sentinela obriga cada consumidor
     *                     a lembrar da regra, e quem esquecer compara o mercado
     *                     contra a classe inteira sem querer. A camada de
     *                     aplicacao expande "classe cheia" nos membros antes de
     *                     construir isto.
     */
    record Classe(short classeId, String slug, Set<Long> gtinsAceitos)
            implements ChaveDeItem {
        public Classe {
            if (slug == null || slug.isBlank()) {
                throw new IllegalArgumentException("slug da classe em branco");
            }
            if (gtinsAceitos == null || gtinsAceitos.isEmpty()) {
                throw new IllegalArgumentException("conjunto aceito vazio: " + slug);
            }
            for (Long gtin : gtinsAceitos) {
                if (gtin == null || gtin <= 0) {
                    throw new IllegalArgumentException(
                            "gtin invalido no conjunto aceito de " + slug + ": " + gtin);
                }
            }
            gtinsAceitos = Set.copyOf(gtinsAceitos);
        }

        @Override
        public String id() {
            return slug;
        }
    }
}
