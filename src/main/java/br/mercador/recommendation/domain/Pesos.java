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

    /** Padrao do projeto: preco 0,50 / completude 0,30 / distancia 0,20. */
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
