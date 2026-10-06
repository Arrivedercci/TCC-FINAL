package br.mercador.ingestion;

/**
 * Parametros de uma consulta a fonte de precos.
 *
 * <p>A fonte busca por TERMO livre, nao por GTIN - uma consulta por termo
 * varre muitos produtos de uma vez.
 */
public record ConsultaPrecos(
        String termo,
        double latitude,
        double longitude,
        int raioKm,
        int janelaHoras,
        int pagina,
        Ordenacao ordenacao
) {
    public enum Ordenacao {
        PRECO_ASC("preco.asc"),
        PRECO_DESC("preco.desc"),
        /** A confirmar se a fonte aceita. Se aceitar, resolve o vies do teto de paginacao. */
        DISTANCIA_ASC("distancia.asc");

        private final String valor;

        Ordenacao(String valor) {
            this.valor = valor;
        }

        public String valor() {
            return valor;
        }
    }

    public ConsultaPrecos {
        if (termo == null || termo.isBlank()) {
            throw new IllegalArgumentException("termo obrigatorio");
        }
        if (pagina < 1) {
            throw new IllegalArgumentException("pagina comeca em 1: " + pagina);
        }
    }
}
