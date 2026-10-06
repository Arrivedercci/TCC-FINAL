package br.mercador.ingestion.adapter.precodahora;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.List;

/** Espelho fiel do JSON da fonte. Nenhuma regra de negocio aqui. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RespostaPrecoDaHora(
        Integer codigo,
        String dataConsulta,
        Integer pagina,
        Integer totalRegistros,
        Integer totalPaginas,
        List<Registro> resultado
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Registro(Produto produto, Estabelecimento estabelecimento) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Produto(
            String codProduto,
            Long gtin,
            Integer ncm,
            String ncmGrupo,
            String cod_nfce,
            String descricao,
            BigDecimal precoUnitario,
            /** Preco ja com desconto: o que o consumidor pagou. Ver precoEfetivo(). */
            BigDecimal precoLiquido,
            BigDecimal precoBruto,
            /**
             * Desconto aplicado. A fonte serializa como double e o valor chega
             * com ruido de ponto flutuante (0.30000000000000027 numa captura
             * real) - por isso BigDecimal, e por isso precoEfetivo() prefere
             * precoLiquido a fazer a subtracao.
             */
            BigDecimal desconto,
            String unidade,
            String data,
            /** NAO USAR: furado acima de 24h. Mantido so para documentar o campo. */
            Long timeSpan
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Estabelecimento(
            String nomeEstabelecimento,
            String cnpj,
            String endLogradouro,
            String endNumero,
            String cep,
            String bairro,
            String municipio,
            Integer codMunicipio,
            String uf,
            Double latitude,
            Double longitude,
            /** Tentativas de geocodificacao. >= 3 indica coordenada duvidosa. */
            Double tentativa
    ) {
    }
}
