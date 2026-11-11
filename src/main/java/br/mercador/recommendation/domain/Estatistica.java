package br.mercador.recommendation.domain;

/**
 * As duas estatisticas que a ponderacao objetiva precisa, num lugar so.
 *
 * <p>Separadas dos calculadores porque o CRITIC e o desvio-padrao usam a mesma
 * definicao de sigma, e duas copias dela divergiriam na primeira correcao — foi
 * exatamente o motivo pelo qual {@code traducao_de_erro} existe no cliente.
 */
final class Estatistica {

    private Estatistica() {
    }

    /**
     * Desvio-padrao AMOSTRAL (n−1).
     *
     * <p>Os mercados da consulta sao uma amostra da regiao, nao a populacao. E,
     * mais concretamente: e a convencao da medicao de referencia em
     * {@code pesos-metodologia.md} 3.1, e trocar por n faria o codigo divergir
     * do documento sem nenhum ganho.
     */
    static double desvioAmostral(double[] valores) {
        int n = valores.length;
        if (n < 2) {
            // Com uma alternativa nao ha dispersao. Zero e a resposta certa, e
            // dividir por (n-1) = 0 daria infinito que contaminaria os pesos.
            return 0.0;
        }
        double media = 0;
        for (double v : valores) {
            media += v;
        }
        media /= n;
        double soma = 0;
        for (double v : valores) {
            double d = v - media;
            soma += d * d;
        }
        return Math.sqrt(soma / (n - 1));
    }

    /**
     * Correlacao de Pearson.
     *
     * <p>Coluna constante tem desvio zero e correlacao indefinida. Devolve 0, e
     * nao NaN: no CRITIC um NaN se espalharia pelos tres pesos e o resultado
     * seria "nenhum peso", quando a leitura correta e "esta coluna nao informa
     * nada sobre as outras". Acontece de verdade — a completude e constante
     * quando todos os mercados tem a cesta inteira.
     */
    static double pearson(double[] a, double[] b) {
        int n = a.length;
        if (n != b.length) {
            throw new IllegalArgumentException(
                    "colunas de tamanhos diferentes: %d e %d".formatted(n, b.length));
        }
        if (n < 2) {
            return 0.0;
        }
        double ma = 0;
        double mb = 0;
        for (int i = 0; i < n; i++) {
            ma += a[i];
            mb += b[i];
        }
        ma /= n;
        mb /= n;

        double num = 0;
        double va = 0;
        double vb = 0;
        for (int i = 0; i < n; i++) {
            double da = a[i] - ma;
            double db = b[i] - mb;
            num += da * db;
            va += da * da;
            vb += db * db;
        }
        if (va <= 0 || vb <= 0) {
            return 0.0;
        }
        return num / Math.sqrt(va * vb);
    }
}
