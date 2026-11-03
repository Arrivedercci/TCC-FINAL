package br.mercador.merchant.persistence;

/** Mercado candidato devolvido pelo pre-filtro geografico. */
public record MercadoProximo(
        String cnpj,
        String nomeFantasia,
        /** Como esta gravado no estabelecimento; pode ser nulo. */
        String bairro,
        double latitude,
        double longitude,
        /** Linha reta, so para ordenar o pre-filtro. A distancia de decisao vem do DistanciaPort. */
        double distanciaLinhaRetaKm
) {
}
