package br.mercador.recommendation.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Quais mercados vencem com ALGUM vetor de pesos — verificado por programacao
 * linear, sem sorteio.
 *
 * <h2>Por que o SMAA nao basta</h2>
 *
 * <p>O {@link Smaa} sorteia vetores e conta quem vence. Isso sustenta a
 * afirmacao "so os mercados X e Y vencem" para os vetores sorteados, mas nao
 * a demonstra para o espaco de pesos inteiro: uma regiao pequena o bastante
 * pode nao receber nenhum sorteio.
 *
 * <h2>O programa linear</h2>
 *
 * <p>Na soma ponderada a nota e linear nos pesos: com as penalidades
 * normalizadas {@code p_i} de cada mercado, {@code s_i(w) = p_i . w}, e menor
 * e melhor. Para cada mercado k resolve-se
 *
 * <pre>
 *   max  t
 *   s.a. (p_i - p_k) . w  >=  t     para todo i != k
 *        w_preco + w_distancia + w_completude = 1,   w >= 0
 * </pre>
 *
 * <p>{@code t*} e a maior vantagem que k consegue sobre o segundo colocado,
 * escolhendo os pesos a seu favor. Tres situacoes:
 *
 * <ul>
 *   <li>{@link Situacao#VENCE}: {@code t* > 0} — existe vetor em que k fica
 *       estritamente na frente de todos (e, por continuidade, uma regiao
 *       inteira em volta dele);</li>
 *   <li>{@link Situacao#SO_EMPATA}: {@code t* = 0} — no melhor caso k empata
 *       com o primeiro. E o caso das lojas de cesta completa no vertice que da
 *       todo o peso a completude;</li>
 *   <li>{@link Situacao#NUNCA_VENCE}: {@code t* < 0}.</li>
 * </ul>
 *
 * <p>O solver e um simplex de tableau escrito aqui, sem biblioteca: o problema
 * tem quatro variaveis e uma restricao por mercado, e o dominio nao importa
 * dependencia de fora (ArquiteturaTest). A regra de Bland evita ciclagem, que
 * importa porque o problema e degenerado de proposito — no vertice da
 * completude, todas as lojas de cesta completa empatam.
 *
 * <p>Recebe {@link WeightedScoring}, e nao qualquer {@link ScoringStrategy},
 * porque o argumento depende da linearidade da soma ponderada. As penalidades
 * sao lidas do proprio motor (ranqueando com pesos unitarios): piso, aparo e
 * normalizacao sao exatamente os da producao. O desempate tambem: nota igual,
 * vence o CNPJ menor, o que so importa para penalidades identicas.
 */
public final class VencedoresPotenciais {

    /** Onde o mercado fica no espaco de pesos. */
    public enum Situacao { VENCE, SO_EMPATA, NUNCA_VENCE }

    /**
     * Uma linha do resultado, por mercado elegivel: a maior vantagem possivel e
     * o vetor de pesos em que ela acontece.
     */
    public record Resultado(String cnpj, String nome, double margem, Pesos pesos,
                            Situacao situacao) {
    }

    /** Abaixo disto a margem e tratada como zero. */
    static final double TOLERANCIA = 1e-9;

    private final WeightedScoring motor;

    public VencedoresPotenciais(WeightedScoring motor) {
        this.motor = Objects.requireNonNull(motor, "motor");
    }

    /**
     * Uma linha por mercado que passa no piso do motor, ordenadas pela margem,
     * da maior para a menor, e depois por CNPJ.
     */
    public List<Resultado> analisar(List<CandidatoMercado> candidatos) {
        Objects.requireNonNull(candidatos, "candidatos");
        Map<String, double[]> penalidades = new LinkedHashMap<>();
        Map<String, String> nomes = new LinkedHashMap<>();
        Criterio[] criterios = {Criterio.PRECO, Criterio.DISTANCIA, Criterio.COMPLETUDE};
        for (int j = 0; j < criterios.length; j++) {
            for (Avaliacao a : motor.ranquear(candidatos, unitario(criterios[j]))) {
                String cnpj = a.mercado().cnpj();
                nomes.put(cnpj, a.mercado().nome());
                penalidades.computeIfAbsent(cnpj, k -> new double[3])[j] =
                        a.contribuicao().get(criterios[j]);
            }
        }
        List<String> cnpjs = new ArrayList<>(penalidades.keySet());
        double[][] p = new double[cnpjs.size()][];
        for (int i = 0; i < cnpjs.size(); i++) {
            p[i] = penalidades.get(cnpjs.get(i));
        }

        List<Resultado> resultado = new ArrayList<>();
        for (int k = 0; k < cnpjs.size(); k++) {
            double[] otimo = resolver(cnpjs, p, k);
            double margem = otimo[0];
            Situacao situacao = margem > TOLERANCIA ? Situacao.VENCE
                    : margem >= -TOLERANCIA ? Situacao.SO_EMPATA : Situacao.NUNCA_VENCE;
            resultado.add(new Resultado(cnpjs.get(k), nomes.get(cnpjs.get(k)),
                    Math.abs(margem) <= TOLERANCIA ? 0.0 : margem,
                    new Pesos(otimo[1], otimo[2], otimo[3]), situacao));
        }
        resultado.sort(Comparator.comparingDouble(Resultado::margem).reversed()
                .thenComparing(Resultado::cnpj));
        return List.copyOf(resultado);
    }

    /**
     * O programa linear do mercado k. Devolve {@code {t*, w_preco, w_distancia,
     * w_completude}}. Package-private para os testes montarem casos com
     * penalidades exatas.
     *
     * <p>Forma usada no simplex. Elimina-se {@code w_completude = 1 - x - y},
     * com {@code x = w_preco} e {@code y = w_distancia}, e desloca-se a margem,
     * {@code t = s - 2}, para todas as variaveis serem nao negativas. Como as
     * penalidades estao em [0, 1], cada diferenca esta em [-1, 1] e
     * {@code t >= -1} e sempre viavel; com o deslocamento de 2, todo lado
     * direito fica positivo e a origem e uma solucao viavel de partida — sem
     * fase 1. Restricao de cada i != k, com {@code d = p_i - p_k}:
     *
     * <pre>
     *   s - (d0 - d2) x - (d1 - d2) y  <=  d2 + 2
     * </pre>
     *
     * <p>mais {@code x + y <= 1}. Maximiza-se s.
     */
    static double[] resolver(List<String> cnpjs, double[][] p, int k) {
        List<double[]> linhas = new ArrayList<>();   // {coef s, coef x, coef y, lado direito}
        for (int i = 0; i < p.length; i++) {
            if (i == k) {
                continue;
            }
            double d0 = p[i][0] - p[k][0];
            double d1 = p[i][1] - p[k][1];
            double d2 = p[i][2] - p[k][2];
            boolean identicas = Math.abs(d0) < 1e-12 && Math.abs(d1) < 1e-12
                    && Math.abs(d2) < 1e-12;
            if (identicas && cnpjs.get(k).compareTo(cnpjs.get(i)) < 0) {
                // Empatam em todo o simplex e k leva o desempate por CNPJ, como
                // no ranking: esta restricao nao o impede de vencer.
                continue;
            }
            linhas.add(new double[]{1.0, -(d0 - d2), -(d1 - d2), d2 + 2.0});
        }
        if (linhas.isEmpty()) {
            // Mercado sozinho (ou que leva todos os desempates): vence com
            // qualquer peso. Margem convencional de 1, pesos uniformes.
            return new double[]{1.0, 1.0 / 3, 1.0 / 3, 1.0 / 3};
        }
        linhas.add(new double[]{0.0, 1.0, 1.0, 1.0});    // x + y <= 1

        double[] solucao = simplex(linhas);             // {s, x, y}
        // Ruido de ponto flutuante do pivoteamento (um -1e-17) nao pode virar
        // peso negativo: Pesos recusa, e com razao.
        double x = Math.max(0.0, solucao[1]);
        double y = Math.max(0.0, solucao[2]);
        if (x + y > 1.0) {
            double soma = x + y;
            x /= soma;
            y /= soma;
        }
        return new double[]{solucao[0] - 2.0, x, y, Math.max(0.0, 1.0 - x - y)};
    }

    /**
     * Simplex de tableau para {@code max s} sujeito a {@code A v <= b},
     * {@code v = (s, x, y) >= 0}, com {@code b >= 0} (a origem e viavel). Regra
     * de Bland para entrar e sair.
     */
    private static double[] simplex(List<double[]> linhas) {
        int m = linhas.size();
        int nVar = 3;
        int colunas = nVar + m + 1;                    // variaveis, folgas, lado direito
        double[][] t = new double[m + 1][colunas];
        int[] base = new int[m];
        for (int r = 0; r < m; r++) {
            double[] l = linhas.get(r);
            t[r][0] = l[0];
            t[r][1] = l[1];
            t[r][2] = l[2];
            t[r][nVar + r] = 1.0;
            t[r][colunas - 1] = l[3];
            base[r] = nVar + r;
        }
        t[m][0] = -1.0;                                // linha do objetivo: max s

        final double eps = 1e-12;
        for (int iteracao = 0; iteracao < 10_000; iteracao++) {
            int entra = -1;
            for (int c = 0; c < colunas - 1; c++) {    // Bland: menor indice com custo negativo
                if (t[m][c] < -eps) {
                    entra = c;
                    break;
                }
            }
            if (entra < 0) {
                break;                                  // otimo
            }
            int sai = -1;
            double melhor = Double.POSITIVE_INFINITY;
            for (int r = 0; r < m; r++) {
                if (t[r][entra] > eps) {
                    double razao = t[r][colunas - 1] / t[r][entra];
                    if (sai < 0 || razao < melhor - eps
                            || (Math.abs(razao - melhor) <= eps && base[r] < base[sai])) {
                        melhor = razao;
                        sai = r;
                    }
                }
            }
            if (sai < 0) {
                throw new IllegalStateException("programa linear ilimitado: nao deveria acontecer, "
                        + "x + y <= 1 e as restricoes dos mercados limitam s");
            }
            pivotear(t, sai, entra);
            base[sai] = entra;
        }

        double[] valores = new double[nVar];
        for (int r = 0; r < m; r++) {
            if (base[r] < nVar) {
                valores[base[r]] = t[r][colunas - 1];
            }
        }
        return valores;
    }

    private static void pivotear(double[][] t, int linha, int coluna) {
        double pivo = t[linha][coluna];
        for (int c = 0; c < t[linha].length; c++) {
            t[linha][c] /= pivo;
        }
        for (int r = 0; r < t.length; r++) {
            if (r == linha || t[r][coluna] == 0.0) {
                continue;
            }
            double fator = t[r][coluna];
            for (int c = 0; c < t[r].length; c++) {
                t[r][c] -= fator * t[linha][c];
            }
        }
    }

    private static Pesos unitario(Criterio criterio) {
        return switch (criterio) {
            case PRECO -> new Pesos(1, 0, 0);
            case DISTANCIA -> new Pesos(0, 1, 0);
            case COMPLETUDE -> new Pesos(0, 0, 1);
        };
    }
}
