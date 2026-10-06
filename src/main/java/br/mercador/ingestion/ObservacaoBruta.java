package br.mercador.ingestion;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Uma observacao de preco vinda de uma fonte externa, ja saneada mas ainda
 * nao persistida. E o formato comum a todos os adapters (ADR-005).
 */
public record ObservacaoBruta(
        long gtin,
        String descricao,
        Integer ncm,
        String categoria,
        String unidade,
        BigDecimal valor,
        Instant dataVenda,
        Instant coletadoEm,
        String chaveOrigem,

        String cnpj,
        String nomeEstabelecimento,
        String logradouro,
        String numero,
        String bairro,
        String cep,
        String municipio,
        int municipioIbge,
        String uf,
        double latitude,
        double longitude,
        Double confiancaGeo
) {
    /** Idade da observacao no momento da coleta. */
    public java.time.Duration idade() {
        return java.time.Duration.between(dataVenda, coletadoEm);
    }
}
