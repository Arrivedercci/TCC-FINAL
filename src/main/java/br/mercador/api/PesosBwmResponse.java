package br.mercador.api;

import br.mercador.recommendation.domain.ResultadoBwm;

/**
 * Os pesos elicitados, com os dois sinais de qualidade da elicitação.
 *
 * <p>{@code mereceRevisao} vai explícito em vez de deixar o cliente derivá-lo
 * de {@code ordemPreservada}: a regra de quando pedir revisão é metodológica e
 * mora no domínio. Se amanhã ela passar a olhar outra coisa, nenhum cliente
 * precisa mudar.
 */
public record PesosBwmResponse(
        PesosDoBwm pesos,

        /**
         * O ξ do modelo linear (Rezaei, 2016). Zero significa respostas
         * perfeitamente consistentes. NÃO se divide pelo índice tabelado — essa
         * razão pertence ao modelo não linear de 2015.
         */
        double xi,

        /** O critério declarado melhor recebeu de fato o maior peso. */
        boolean ordemPreservada,

        /** Vale pedir ao respondente que revise as respostas. */
        boolean mereceRevisao
) {
    public record PesosDoBwm(double preco, double distancia, double completude) {
    }

    public static PesosBwmResponse de(ResultadoBwm resultado) {
        return new PesosBwmResponse(
                new PesosDoBwm(
                        resultado.pesos().preco(),
                        resultado.pesos().distancia(),
                        resultado.pesos().completude()),
                resultado.xi(),
                resultado.ordemPreservada(),
                resultado.mereceRevisao());
    }
}
