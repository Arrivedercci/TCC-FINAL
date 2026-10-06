package br.mercador.merchant.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Estabelecimento.
 *
 * <p>A coluna {@code localizacao} (geometry) e GERADA pelo banco a partir de
 * latitude/longitude e por isso NAO e mapeada aqui. Consultas espaciais usam
 * SQL nativo - o JPA nunca precisa conhecer tipo espacial.
 */
@Entity
@Table(name = "estabelecimento")
public class EstabelecimentoEntity {

    @Id
    @Column(length = 14)
    private String cnpj;

    @Column(name = "nome_fantasia", nullable = false)
    private String nomeFantasia;

    private String logradouro;
    private String numero;
    private String bairro;
    @Column(length = 8)
    private String cep;
    private String municipio;

    @Column(name = "municipio_ibge", nullable = false)
    private Integer municipioIbge;

    @Column(length = 2)
    private String uf;

    @Column(nullable = false)
    private Double latitude;

    @Column(nullable = false)
    private Double longitude;

    @Column(name = "confianca_geo")
    private BigDecimal confiancaGeo;

    @Column(name = "criado_em", insertable = false, updatable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", insertable = false, updatable = false)
    private Instant atualizadoEm;

    protected EstabelecimentoEntity() {
    }

    public String getCnpj() {
        return cnpj;
    }

    public String getNomeFantasia() {
        return nomeFantasia;
    }

    public String getLogradouro() {
        return logradouro;
    }

    public String getNumero() {
        return numero;
    }

    public String getBairro() {
        return bairro;
    }

    public String getCep() {
        return cep;
    }

    public String getMunicipio() {
        return municipio;
    }

    public Integer getMunicipioIbge() {
        return municipioIbge;
    }

    public String getUf() {
        return uf;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public BigDecimal getConfiancaGeo() {
        return confiancaGeo;
    }
}
