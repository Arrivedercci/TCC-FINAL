package br.mercador.ingestion;

import java.util.List;

/**
 * Observacoes aproveitadas mais a contabilidade do que foi descartado.
 *
 * <p>Existe por causa de uma consequencia registrada no ADR-011: o saneamento
 * acontece no adapter, e registros descartados sumiriam em silencio. Sem estes
 * contadores, uma queda de qualidade da fonte - ou uma mudanca no formato dela -
 * passaria despercebida ate alguem estranhar os resultados.
 */
public record ResultadoMapeamento(
        List<ObservacaoBruta> observacoes,
        int recebidos,
        int descartadosSemGtin,
        int descartadosGeoDuvidosa,
        int descartadosIncompletos,
        /** Desconto grande demais para ser promocao (Achado 68, limiar provisorio). */
        int descartadosDescontoImplausivel
) {
    public ResultadoMapeamento {
        observacoes = observacoes == null ? List.of() : List.copyOf(observacoes);
    }

    public static ResultadoMapeamento vazio() {
        return new ResultadoMapeamento(List.of(), 0, 0, 0, 0, 0);
    }

    public int aproveitados() {
        return observacoes.size();
    }

    /** Fracao aproveitada. Queda brusca entre ciclos = investigar a fonte. */
    public double taxaAproveitamento() {
        return recebidos == 0 ? 0.0 : (double) aproveitados() / recebidos;
    }

    public ResultadoMapeamento somar(ResultadoMapeamento outro) {
        var juntas = new java.util.ArrayList<>(this.observacoes);
        juntas.addAll(outro.observacoes);
        return new ResultadoMapeamento(
                juntas,
                this.recebidos + outro.recebidos,
                this.descartadosSemGtin + outro.descartadosSemGtin,
                this.descartadosGeoDuvidosa + outro.descartadosGeoDuvidosa,
                this.descartadosIncompletos + outro.descartadosIncompletos,
                this.descartadosDescontoImplausivel + outro.descartadosDescontoImplausivel);
    }
}
