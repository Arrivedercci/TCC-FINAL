package br.mercador.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Set;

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
    /**
     * Um item da lista, em uma das tres formas (ADR-013 5):
     *
     * <pre>
     * { "gtin": 7898403782387, "quantidade": 6 }
     * { "classe": "acucar-cristal-1kg", "quantidade": 3 }
     * { "classe": "cafe-torrado-250g", "gtinsAceitos": [7891021006071], "quantidade": 2 }
     * </pre>
     *
     * <p>MUDANCA ADITIVA: {@code gtin} era {@code long} obrigatorio e passou a
     * {@code Long} opcional. Um corpo que so manda {@code gtin} e
     * {@code quantidade} — que e o que o app Flutter e o
     * {@code consultar-recomendacao.ps1} mandam hoje — continua valido e
     * continua significando o mesmo.
     *
     * <p>Misturar os modos numa lista e permitido e util: fixa o cafe, aceita
     * substituicao no resto.
     */
    public record Item(
            Long gtin,
            String classe,
            Set<Long> gtinsAceitos,
            @Positive(message = "quantidade deve ser positiva") int quantidade) {

        @AssertTrue(message = "informe exatamente um entre 'gtin' e 'classe'")
        public boolean isChaveUnica() {
            return (gtin != null) != (classe != null && !classe.isBlank());
        }

        @AssertTrue(message = "gtin invalido")
        public boolean isGtinValido() {
            return gtin == null || gtin > 0;
        }

        /**
         * {@code gtinsAceitos} so com {@code classe}, e nao vazio.
         *
         * <p>Ausente significa a classe inteira, expandida no servidor. Vazio
         * seria diferente — "aceito nenhuma marca" — e nao e uma consulta que
         * faca sentido fazer; recusar e melhor que tratar como "todas", que e o
         * oposto do que o campo diz.
         */
        @AssertTrue(message = "'gtinsAceitos' so faz sentido com 'classe', e nao pode ser vazio")
        public boolean isConjuntoAceitoCoerente() {
            if (gtinsAceitos == null) {
                return true;
            }
            if (gtinsAceitos.isEmpty()) {
                return false;
            }
            return classe != null && !classe.isBlank();
        }
    }

    public record PesosRequest(double preco, double distancia, double completude) {
    }
}
