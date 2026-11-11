package br.mercador.recommendation.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * SMAA — Stochastic Multicriteria Acceptability Analysis.
 *
 * <p>Lahdelma, Hokkanen &amp; Salminen (1998), <i>EJOR</i> 106; SMAA-2 em
 * Lahdelma &amp; Salminen (2001), <i>Operations Research</i> 49(3).
 *
 * <p>Em vez de escolher um vetor de pesos, amostra-se o SIMPLEX INTEIRO —
 * milhares de vetores uniformes sobre {@code w >= 0, soma(w) = 1} — roda-se o
 * ranking em cada um, e reporta-se por mercado:
 *
 * <ul>
 *   <li><b>indice de aceitabilidade de primeiro lugar</b> ({@code b1}): em que
 *       fracao do espaco de pesos aquele mercado vence;</li>
 *   <li><b>vetor de pesos central</b>: a media dos vetores em que ele venceu —
 *       o peso TIPICO de quem escolheria aquele mercado.</li>
 * </ul>
 *
 * <h2>Qual pergunta ele responde, e por que ela e a mais interessante</h2>
 *
 * <p>A estimacao (BWM) responde "que pesos usar por padrao". O SMAA responde
 * "quanto a escolha do peso importa". Com a decisao de um respondente so
 * (pesos-metodologia.md 4), a segunda pergunta e a principal defesa contra "e
 * se a preferencia do autor nao for a do usuario?".
 *
 * <p>E ele tem uma pergunta concreta a responder neste trabalho: o BWM poe
 * completude em 0,644 e o CRITIC poe distancia em 0,403 — eles discordam sobre
 * o criterio dominante. O SMAA diz se essa discordancia MUDA a recomendacao ou
 * se os dois vetores caem na mesma regiao do simplex quanto ao vencedor. Se o
 * mesmo mercado vence em ambos, a discordancia e teorica.
 *
 * <h2>A semente e declarada, e isso nao e zelo</h2>
 *
 * <p>O resultado e estocastico. Sem semente fixa, dois rodadas dao numeros
 * levemente diferentes e o que esta na monografia deixa de ser reproduzivel —
 * e e o mesmo problema que fez o arquivo de bracos ser congelado em CSV em vez
 * de recalculado. A semente entra no artefato.
 *
 * <h2>Amostragem uniforme no simplex, e o jeito errado de fazer</h2>
 *
 * <p>O jeito ingenuo — sortear tres uniformes e dividir pela soma — NAO e
 * uniforme no simplex: concentra massa no centro e subamostra os vertices,
 * exatamente a regiao onde o ranking muda. O correto para n = 3 e sortear duas
 * uniformes, ordena-las, e tomar os tres intervalos que elas definem em [0,1]
 * — equivalente a uma Dirichlet(1,1,1), que e a uniforme no simplex.
 */
public final class Smaa {

    /** Uma linha do resultado, por mercado. */
    public record Aceitabilidade(
            String cnpj,
            String nome,
            int vitorias,
            double b1,
            Pesos pesoCentral
    ) {
    }

    /** O resultado inteiro, com o que torna a rodada reproduzivel. */
    public record ResultadoSmaa(
            long semente,
            int amostras,
            int alternativas,
            List<Aceitabilidade> porMercado
    ) {
        public ResultadoSmaa {
            porMercado = List.copyOf(porMercado);
        }

        /** Quantos mercados vencem em alguma parte do espaco de pesos. */
        public long mercadosQueVencemEmAlgumLugar() {
            return porMercado.stream().filter(a -> a.vitorias() > 0).count();
        }
    }

    private final long semente;
    private final int amostras;

    public Smaa(long semente, int amostras) {
        if (amostras < 1) {
            throw new IllegalArgumentException("amostras deve ser positivo: " + amostras);
        }
        this.semente = semente;
        this.amostras = amostras;
    }

    public ResultadoSmaa analisar(List<CandidatoMercado> candidatos, ScoringStrategy motor) {
        Objects.requireNonNull(candidatos, "candidatos");
        Objects.requireNonNull(motor, "motor");
        if (candidatos.isEmpty()) {
            throw new IllegalArgumentException("sem candidatos: nao ha espaco de pesos a varrer");
        }

        Map<String, Integer> vitorias = new HashMap<>();
        Map<String, double[]> somaDosPesos = new HashMap<>();
        Map<String, String> nomes = new HashMap<>();
        for (CandidatoMercado c : candidatos) {
            nomes.put(c.cnpj(), c.nome());
        }

        Random sorteio = new Random(semente);
        int efetivas = 0;
        for (int i = 0; i < amostras; i++) {
            Pesos pesos = sortearNoSimplex(sorteio);
            List<Avaliacao> ranking = motor.ranquear(candidatos, pesos);
            if (ranking.isEmpty()) {
                // O motor pode devolver vazio quando o piso de completude corta
                // todos. Nao e erro, e nao ha vencedor a contar — mas tambem
                // nao se pode fingir que a amostra valeu, senao o b1 fica
                // dividido por um denominador que inclui sorteios sem resposta.
                continue;
            }
            efetivas++;
            String vencedor = ranking.get(0).mercado().cnpj();
            vitorias.merge(vencedor, 1, Integer::sum);
            double[] acumulado = somaDosPesos.computeIfAbsent(vencedor, k -> new double[3]);
            acumulado[0] += pesos.preco();
            acumulado[1] += pesos.distancia();
            acumulado[2] += pesos.completude();
        }

        if (efetivas == 0) {
            throw new IllegalStateException(
                    "nenhum dos " + amostras + " sorteios produziu ranking: o piso de "
                            + "completude do motor corta todos os candidatos, e o SMAA nao "
                            + "tem o que medir");
        }

        List<Aceitabilidade> linhas = new ArrayList<>();
        for (CandidatoMercado c : candidatos) {
            int v = vitorias.getOrDefault(c.cnpj(), 0);
            linhas.add(new Aceitabilidade(c.cnpj(), nomes.get(c.cnpj()), v,
                    (double) v / efetivas, pesoCentral(somaDosPesos.get(c.cnpj()), v)));
        }
        linhas.sort(Comparator.comparingDouble(Aceitabilidade::b1).reversed()
                .thenComparing(Aceitabilidade::cnpj));

        return new ResultadoSmaa(semente, efetivas, candidatos.size(), linhas);
    }

    /**
     * O peso tipico de quem escolheria este mercado.
     *
     * <p>Nulo quando ele nunca venceu — e nulo, nao o vetor uniforme: um
     * mercado que nao vence em parte nenhuma do simplex nao tem "peso tipico
     * de quem o escolheria", e preencher com (1/3, 1/3, 1/3) inventaria um
     * respondente que nao existe.
     */
    private static Pesos pesoCentral(double[] soma, int vitorias) {
        if (soma == null || vitorias == 0) {
            return null;
        }
        double preco = soma[0] / vitorias;
        double distancia = soma[1] / vitorias;
        return new Pesos(preco, distancia, 1.0 - preco - distancia);
    }

    /**
     * Um vetor uniforme no simplex de tres criterios.
     *
     * <p>Duas uniformes ordenadas definem tres intervalos em [0,1], e os
     * comprimentos deles sao uma Dirichlet(1,1,1) — a uniforme no simplex. A
     * completude leva o resto em vez de ser calculada, para a soma ser
     * exatamente 1 e o construtor de {@link Pesos} nao recusar por erro de
     * ponto flutuante.
     */
    static Pesos sortearNoSimplex(Random sorteio) {
        double a = sorteio.nextDouble();
        double b = sorteio.nextDouble();
        double menor = Math.min(a, b);
        double maior = Math.max(a, b);
        double preco = menor;
        double distancia = maior - menor;
        return new Pesos(preco, distancia, 1.0 - preco - distancia);
    }
}
