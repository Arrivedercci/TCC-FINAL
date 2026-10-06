package br.mercador.api;

import br.mercador.catalog.persistence.ProdutoEntity;

import java.math.BigDecimal;

/**
 * Produto como o cliente precisa dele para montar a lista de compras.
 *
 * <p>Deliberadamente menor que a entidade: {@code criado_em} e
 * {@code atualizado_em} sao metadados de ingestao e nao interessam a quem esta
 * escolhendo o que comprar.
 *
 * <p>O GTIN vai como String. Em JSON ele seria um number de 13 digitos, e
 * JavaScript (logo, Flutter Web via JS interop e qualquer cliente que passe por
 * JSON.parse) perde precisao acima de 2^53. Treze digitos ainda cabem, mas o
 * DUN-14 do atacado nao cabe com folga - e a hora de decidir isso e antes de
 * existir cliente, nao depois.
 */
public record ProdutoResponse(
        String gtin,
        String descricao,
        String marca,
        String unidadeMedida,
        BigDecimal quantidadeEmbalagem,
        String categoria
) {
    public static ProdutoResponse de(ProdutoEntity produto) {
        return new ProdutoResponse(
                String.valueOf(produto.getGtin()),
                produto.getDescricaoCanonica(),
                produto.getMarca(),
                produto.getUnidadeMedida(),
                produto.getQuantidadeEmbalagem(),
                produto.getCategoria());
    }
}
