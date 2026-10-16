package br.mercador.merchant.persistence;

/**
 * Um bairro da base, com um ponto de referência e quantos mercados tem.
 *
 * @param bairro    como está gravado no estabelecimento (a fonte grava em
 *                  caixa alta e sem acento; a formatação é da apresentação)
 * @param latitude  mediana da latitude dos mercados DO BAIRRO, não o centro
 *                  do bairro. Mediana e não média porque o campo bairro da
 *                  fonte tem rótulo errado — ver o reader
 * @param longitude idem, para a longitude
 * @param mercados  quantos mercados do bairro têm preço vigente
 */
public record BairroDeReferencia(
        String bairro,
        double latitude,
        double longitude,
        int mercados
) {
}
