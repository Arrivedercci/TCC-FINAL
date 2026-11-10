package br.mercador.recommendation.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A marca que venceu a disputa num mercado, para um item da lista.
 *
 * <p>Num mercado, o item esta atendido se QUALQUER GTIN do conjunto aceito tem
 * preco vigente ali, e vale o MENOR deles (ADR-013 2). Quem escolhe o vencedor
 * e o {@code DISTINCT ON} do leitor de precos, depois do filtro de idade — e e
 * precisamente isso que deixa o {@link MontadorDeCandidato} sem saber se a
 * chave era um SKU ou uma classe: ele recebe uma oferta por item, ja resolvida.
 *
 * <p>No modo SKU o conjunto aceito tem um elemento, a disputa tem um
 * participante, e esta mesma forma chega ao montador.
 */
public record OfertaLocal(long gtin, String marca, BigDecimal valor) {
    public OfertaLocal {
        Objects.requireNonNull(valor, "valor");
        if (gtin <= 0) {
            throw new IllegalArgumentException("gtin invalido: " + gtin);
        }
        if (valor.signum() < 0) {
            throw new IllegalArgumentException("valor negativo no gtin " + gtin);
        }
    }
}
