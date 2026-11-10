package br.mercador.basket.domain;

/**
 * Um item da lista de compras: o que se quer, e quantos.
 *
 * <p>Somente produtos COM GTIN entram na comparacao entre mercados. Produtos
 * sem GTIN tem codigo interno a loja (CNPJ + sequencial) e nao sao comparaveis
 * entre estabelecimentos — e por isso {@link ChaveDeItem} se resolve sempre em
 * um conjunto de GTINs, nunca em texto livre.
 *
 * <p>ESTE RECORD MUDOU DE FORMA (ADR-013 4). Era {@code (long gtin, int
 * quantidade)}. O GTIN direto nao conseguia expressar "qualquer uma destas
 * quatro marcas", e era isso que fazia a completude medir coincidencia de marca
 * em vez de sortimento: 32 dos 114 mercados de 22/09 apareciam com um item so, e
 * nao eram mercados que vendiam so leite — eram mercados que vendiam leite de
 * outra marca.
 */
public record ItemDaLista(ChaveDeItem chave, int quantidade) {
    public ItemDaLista {
        if (chave == null) {
            throw new IllegalArgumentException("chave do item nula");
        }
        if (quantidade <= 0) {
            throw new IllegalArgumentException("quantidade deve ser positiva: " + quantidade);
        }
    }

    /** Atalho para o caso limite, que e o modo por SKU. */
    public static ItemDaLista porGtin(long gtin, int quantidade) {
        return new ItemDaLista(new ChaveDeItem.Sku(gtin), quantidade);
    }

    /** Identidade do item dentro da requisicao. Chave dos mapas de preco. */
    public String id() {
        return chave.id();
    }
}
