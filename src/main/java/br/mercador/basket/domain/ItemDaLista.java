package br.mercador.basket.domain;

/**
 * Um item da lista de compras, ja resolvido para um GTIN.
 *
 * <p>Somente produtos COM GTIN entram na comparacao entre mercados. Produtos
 * sem GTIN tem codigo interno a loja (CNPJ + sequencial) e nao sao comparaveis
 * entre estabelecimentos.
 */
public record ItemDaLista(long gtin, int quantidade) {
    public ItemDaLista {
        if (gtin <= 0) {
            throw new IllegalArgumentException("gtin invalido: " + gtin);
        }
        if (quantidade <= 0) {
            throw new IllegalArgumentException("quantidade deve ser positiva: " + quantidade);
        }
    }
}
