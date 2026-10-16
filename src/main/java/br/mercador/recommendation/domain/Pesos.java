package br.mercador.recommendation.domain;

/**
 * Pesos do modelo de Pontuacao Ponderada (ADR-007).
 *
 * <p>Invariantes, validadas na construcao: todos os pesos sao nao-negativos
 * e somam exatamente 1. Sao invariantes de dominio, nao validacao de
 * formulario: um conjunto de pesos que nao soma 1 torna os scores
 * incomparaveis entre consultas e quebra a equivalencia
 * {@code scoreBeneficio = 1 - scoreCusto}.
 */
public record Pesos(double preco, double distancia, double completude) {

    private static final double TOLERANCIA = 1e-9;

    public Pesos {
        if (preco < 0 || distancia < 0 || completude < 0) {
            throw new IllegalArgumentException(
                "Pesos nao podem ser negativos: preco=%s, distancia=%s, completude=%s"
                    .formatted(preco, distancia, completude));
        }
        double soma = preco + distancia + completude;
        if (Math.abs(soma - 1.0) > TOLERANCIA) {
            throw new IllegalArgumentException(
                "Pesos devem somar 1.0, mas somam %s".formatted(soma));
        }
    }

    /**
     * Um vetor neutro, usado por testes que precisam de pesos quaisquer para
     * exercitar o motor de pontuacao.
     *
     * <p><b>Nao sao os pesos do projeto.</b> Os pesos do projeto vem de uma
     * elicitacao BWM — ver {@link ElicitacaoDeReferencia} — e em producao saem
     * de {@code mercador.recomendacao.peso-*}. Os numeros abaixo sao anteriores
     * a elicitacao e sobreviveram so porque varios testes dependem deles para
     * suas asserticoes de ordenacao; troca-los mudaria os testes sem mudar
     * nada do sistema.
     */
    public static Pesos padrao() {
        return new Pesos(0.50, 0.20, 0.30);
    }

    public double de(Criterio criterio) {
        return switch (criterio) {
            case PRECO -> preco;
            case DISTANCIA -> distancia;
            case COMPLETUDE -> completude;
        };
    }
}
