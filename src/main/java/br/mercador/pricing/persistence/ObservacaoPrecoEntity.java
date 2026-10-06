package br.mercador.pricing.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/** Log append-only de observacoes de preco (ADR-003). */
@Entity
@Table(name = "observacao_preco")
public class ObservacaoPrecoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long gtin;

    @Column(nullable = false, length = 14)
    private String cnpj;

    @Column(nullable = false)
    private BigDecimal valor;

    @Column(name = "data_venda", nullable = false)
    private Instant dataVenda;

    @Column(name = "coletado_em", nullable = false)
    private Instant coletadoEm;

    @Column(name = "descricao_bruta")
    private String descricaoBruta;

    @Column(name = "unidade_bruta")
    private String unidadeBruta;

    @Column(nullable = false)
    private String fonte;

    @Column(name = "chave_origem")
    private String chaveOrigem;

    protected ObservacaoPrecoEntity() {
    }

    public Long getId() {
        return id;
    }

    public Long getGtin() {
        return gtin;
    }

    public String getCnpj() {
        return cnpj;
    }

    public BigDecimal getValor() {
        return valor;
    }

    public Instant getDataVenda() {
        return dataVenda;
    }

    public Instant getColetadoEm() {
        return coletadoEm;
    }

    public String getDescricaoBruta() {
        return descricaoBruta;
    }

    public String getUnidadeBruta() {
        return unidadeBruta;
    }

    public String getFonte() {
        return fonte;
    }

    public String getChaveOrigem() {
        return chaveOrigem;
    }
}
