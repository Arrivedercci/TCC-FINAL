package br.mercador.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RecomendacaoRequest(
        @NotEmpty(message = "informe ao menos um item")
        @Size(max = 100, message = "no maximo 100 itens por lista")
        @Valid List<Item> itens,

        @DecimalMin(value = "-90.0") @DecimalMax(value = "90.0")
        double latitude,

        @DecimalMin(value = "-180.0") @DecimalMax(value = "180.0")
        double longitude,

        Double raioKm,
        Integer municipioIbge,

        /** Opcional. Nulo usa o padrao do sistema; se informado, deve somar 1. */
        @Valid PesosRequest pesos
) {
    public record Item(
            @Positive(message = "gtin invalido") long gtin,
            @Positive(message = "quantidade deve ser positiva") int quantidade) {
    }

    public record PesosRequest(double preco, double distancia, double completude) {
    }
}
