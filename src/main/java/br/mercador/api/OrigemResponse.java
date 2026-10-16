package br.mercador.api;

import br.mercador.merchant.persistence.BairroDeReferencia;

/**
 * Uma origem que o cliente pode adotar.
 *
 * <p>A coordenada vai no corpo, e não fica no servidor atrás de um
 * identificador de bairro, para que escolher uma origem seja uma operação
 * local: o cliente busca a lista uma vez e resolve a escolha sem nova ida à
 * rede. Isso não expõe nada — são pontos derivados de endereços públicos de
 * estabelecimentos, não posição de pessoa.
 */
public record OrigemResponse(
        String bairro,
        double latitude,
        double longitude,
        int mercados
) {
    public static OrigemResponse de(BairroDeReferencia bairro) {
        return new OrigemResponse(
                bairro.bairro(),
                bairro.latitude(),
                bairro.longitude(),
                bairro.mercados());
    }
}
