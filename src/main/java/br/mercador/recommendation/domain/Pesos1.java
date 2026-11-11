package br.mercador.recommendation.domain;

import java.util.Arrays;

/**
 * Transforma tres numeros nao-negativos num {@link Pesos} que soma 1.
 *
 * <p>O nome e feio de proposito: ele diz o que a classe faz — normalizar para
 * somar UM — e nao ha um nome bonito que diga isso sem virar
 * {@code NormalizadorDePesos}, que colidiria na leitura com
 * {@link Normalizador}, que normaliza criterio e nao peso.
 *
 * <p>Existe porque os tres calculadores terminam no mesmo passo, e porque o
 * caso degenerado tem de ser tratado UMA vez: quando a soma e zero — nenhum
 * criterio discrimina nada — dividir daria NaN, e {@link Pesos} recusaria o
 * vetor com uma mensagem sobre somar 1 que esconderia a causa real.
 */
final class Pesos1 {

    private Pesos1() {
    }

    static Pesos normalizar(double[] bruto, String metodo) {
        double soma = Arrays.stream(bruto).sum();
        if (!Double.isFinite(soma)) {
            throw new IllegalStateException(
                    "%s produziu valor nao finito: %s".formatted(metodo, Arrays.toString(bruto)));
        }
        if (soma <= 0) {
            throw new IllegalStateException(
                    ("%s nao conseguiu distinguir nenhum criterio: todos os componentes sao "
                            + "zero (%s). Isso acontece quando as tres colunas da matriz sao "
                            + "constantes — nao ha dispersao a medir, e qualquer vetor de pesos "
                            + "seria arbitrario.")
                            .formatted(metodo, Arrays.toString(bruto)));
        }
        double preco = bruto[Criterio.PRECO.ordinal()] / soma;
        double distancia = bruto[Criterio.DISTANCIA.ordinal()] / soma;
        // A completude leva o resto, em vez de ser dividida tambem: assim a
        // soma e exatamente 1 e o construtor de Pesos nao recusa por 1e-17 de
        // erro de ponto flutuante acumulado em tres divisoes.
        return new Pesos(preco, distancia, 1.0 - preco - distancia);
    }
}
