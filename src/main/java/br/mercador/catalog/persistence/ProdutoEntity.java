package br.mercador.catalog.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "produto")
public class ProdutoEntity {

    @Id
    private Long gtin;

    @Column(name = "descricao_canonica", nullable = false)
    private String descricaoCanonica;

    private String marca;

    @Column(name = "unidade_medida")
    private String unidadeMedida;

    @Column(name = "quantidade_embalagem")
    private BigDecimal quantidadeEmbalagem;

    private Integer ncm;

    private String categoria;

    @Column(name = "criado_em", insertable = false, updatable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", insertable = false, updatable = false)
    private Instant atualizadoEm;

    protected ProdutoEntity() {
    }

    public Long getGtin() {
        return gtin;
    }

    public String getDescricaoCanonica() {
        return descricaoCanonica;
    }

    public String getMarca() {
        return marca;
    }

    public String getUnidadeMedida() {
        return unidadeMedida;
    }

    public BigDecimal getQuantidadeEmbalagem() {
        return quantidadeEmbalagem;
    }

    public Integer getNcm() {
        return ncm;
    }

    public String getCategoria() {
        return categoria;
    }

    public Instant getCriadoEm() {
        return criadoEm;
    }

    public Instant getAtualizadoEm() {
        return atualizadoEm;
    }
}
