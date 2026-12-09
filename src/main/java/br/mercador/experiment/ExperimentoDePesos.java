package br.mercador.experiment;

import br.mercador.recommendation.RecomendacaoProperties;
import br.mercador.recommendation.domain.VencedoresPotenciais;
import br.mercador.recommendation.domain.Avaliacao;
import br.mercador.recommendation.domain.CandidatoMercado;
import br.mercador.recommendation.domain.Criterio;
import br.mercador.recommendation.domain.ElicitacaoDeReferencia;
import br.mercador.recommendation.domain.MatrizDeDecisao;
import br.mercador.recommendation.domain.Pesos;
import br.mercador.recommendation.domain.PesosPorCritic;
import br.mercador.recommendation.domain.PesosPorDesvioPadrao;
import br.mercador.recommendation.domain.PesosPorEntropia;
import br.mercador.recommendation.domain.PonderacaoObjetiva;
import br.mercador.recommendation.domain.ResultadoBwm;
import br.mercador.recommendation.domain.Smaa;
import br.mercador.recommendation.domain.WeightedScoring;
import br.mercador.shared.csv.Csv;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * O experimento dos quatro bracos de PONDERACAO (pesos-metodologia.md 8).
 *
 * <pre>
 * mvn spring-boot:run -Dspring-boot.run.profiles=experimento-pesos
 * </pre>
 *
 * <p>Quatro vetores de pesos sobre a MESMA matriz de decisao, quatro rankings, e
 * a pergunta "quanto o metodo de ponderacao muda a recomendacao?" respondida com
 * numero — mais o SMAA, que varre o espaco de pesos inteiro.
 *
 * <h2>Ele CONSOME o artefato do experimento de classe, e isso e deliberado</h2>
 *
 * <p>A entrada e o {@code ranking.csv} de
 * {@link ExperimentoClasseVsSku}, nao o banco. Tres razoes:
 *
 * <ol>
 *   <li><b>Os dois experimentos ficam provadamente sobre a mesma matriz.</b> Se
 *       este runner remontasse os bracos a partir do banco, uma carga diferente
 *       entre as duas execucoes passaria sem sintoma — e a tabela de pesos
 *       descreveria uma populacao e a de substituicao outra;</li>
 *   <li>o CSV <b>e</b> a matriz congelada, que e exatamente o que se quer para
 *       reproduzibilidade — mesmo motivo pelo qual o arquivo de bracos e
 *       congelado em vez de recalculado;</li>
 *   <li>evita duplicar a montagem de bracos, que vive no outro runner e nao
 *       precisa de duas copias para divergirem.</li>
 * </ol>
 *
 * <p>A consequencia e que o experimento de classe tem de rodar ANTES. O runner
 * recusa com mensagem clara se o arquivo nao existir.
 *
 * <h2>O braco de substituicao e DECLARADO, nao escolhido na hora</h2>
 *
 * <p>Padrao {@code cheia}, por decisao de 10/11/2026 tomada antes de este codigo
 * existir (pesos-metodologia.md 8.1): e o modo que o app entrega, e e onde o
 * CRITIC exerce o termo de conflito. O braco SKU roda como sensibilidade.
 *
 * <h2>Duas convencoes de normalizacao, de proposito</h2>
 *
 * <p>Os PESOS saem da matriz <b>sem aparo de outliers</b>: se o peso objetivo
 * dependesse do percentil de aparo, ele nao estaria sendo extraido do dado e sim
 * de uma escolha de configuracao, o que derruba o argumento da familia inteira.
 * O RANKING usa o percentil de producao, porque a pergunta ali e "que ranking o
 * sistema produz com cada vetor". Perguntas diferentes, convencoes diferentes, e
 * as duas vao para {@code configuracao.csv}.
 *
 * <p>O ranking roda <b>sem piso</b>: as alternativas sao exatamente as linhas do
 * CSV de entrada, que ja refletem o piso da rodada que o gerou. Filtrar de novo
 * faria os pesos serem medidos sobre um conjunto e o ranking sobre outro.
 */
@Component
@Profile("experimento-pesos")
public class ExperimentoDePesos implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ExperimentoDePesos.class);

    /** O baseline declarado da pesos-metodologia.md 8, braco 1. */
    private static final Pesos BASELINE = Pesos.padrao();

    private final RecomendacaoProperties config;
    private final Path entrada;
    private final String braco;
    private final Path saida;
    private final long semente;
    private final int amostras;
    private final double percentilDosPesos;

    public ExperimentoDePesos(
            RecomendacaoProperties config,
            @Value("${mercador.experimento-pesos.entrada:"
                    + "resultados/experimento-classe-10nov/ranking.csv}") String entrada,
            @Value("${mercador.experimento-pesos.braco:cheia}") String braco,
            @Value("${mercador.experimento-pesos.saida:resultados/experimento-pesos}")
            String saida,
            @Value("${mercador.experimento-pesos.semente:20261110}") long semente,
            @Value("${mercador.experimento-pesos.amostras:100000}") int amostras,
            @Value("${mercador.experimento-pesos.percentil-dos-pesos:1.0}")
            double percentilDosPesos) {
        this.config = config;
        this.entrada = Path.of(entrada);
        this.braco = braco;
        this.saida = Path.of(saida);
        this.semente = semente;
        this.amostras = amostras;
        this.percentilDosPesos = percentilDosPesos;
    }

    /** Um vetor de pesos com a procedencia dele. */
    private record Braco(String nome, String procedencia, Pesos pesos) {
    }

    @Override
    public void run(String... args) throws IOException {
        log.info("Configuracao efetiva: entrada '{}', braco de substituicao '{}', "
                        + "percentil dos PESOS {}, percentil do RANKING {}, "
                        + "semente {}, amostras {}.",
                entrada, braco, num(percentilDosPesos, 2),
                num(config.percentilCorte(), 2), semente, amostras);

        List<CandidatoMercado> candidatos = lerMatriz();
        log.info("Matriz de decisao: {} alternativas do braco '{}'.",
                candidatos.size(), braco);

        var matriz = MatrizDeDecisao.de(candidatos, percentilDosPesos);
        var critic = new PesosPorCritic();
        List<PonderacaoObjetiva> objetivos =
                List.of(new PesosPorEntropia(), critic, new PesosPorDesvioPadrao());

        ResultadoBwm bwm = ElicitacaoDeReferencia.resultado();
        List<Braco> bracos = new ArrayList<>();
        bracos.add(new Braco("Baseline", "julgamento declarado (ADR-007 rev. 2)", BASELINE));
        bracos.add(new Braco("BWM", "elicitacao do autor, xi^L = " + num(bwm.xi(), 4),
                bwm.pesos()));
        for (PonderacaoObjetiva metodo : objetivos) {
            bracos.add(new Braco(metodo.nome(),
                    "extraido da matriz (" + candidatos.size() + " alternativas)",
                    metodo.pesos(matriz)));
        }

        for (Braco b : bracos) {
            log.info("Braco '{}': preco {}, distancia {}, completude {}  [{}]",
                    b.nome(), num(b.pesos().preco(), 4), num(b.pesos().distancia(), 4),
                    num(b.pesos().completude(), 4), b.procedencia());
        }

        // Sem piso: as alternativas sao exatamente as linhas do CSV, que ja
        // refletem o piso da rodada que o gerou. Com o percentil de PRODUCAO,
        // porque aqui a pergunta e que ranking o sistema produz.
        var motor = new WeightedScoring(config.percentilCorte(), 0.0);
        Map<String, List<Avaliacao>> rankings = new LinkedHashMap<>();
        for (Braco b : bracos) {
            rankings.put(b.nome(), motor.ranquear(candidatos, b.pesos()));
        }

        Smaa.ResultadoSmaa smaa = new Smaa(semente, amostras).analisar(candidatos, motor);
        log.info("SMAA: {} de {} mercados vencem em alguma parte do espaco de pesos.",
                smaa.mercadosQueVencemEmAlgumLugar(), smaa.alternativas());

        // A mesma pergunta respondida sem sorteio: o que o SMAA sustenta para os
        // vetores sorteados, um programa linear por mercado demonstra para o
        // simplex inteiro (VencedoresPotenciais).
        List<VencedoresPotenciais.Resultado> lp =
                new VencedoresPotenciais(motor).analisar(candidatos);
        log.info("Programacao linear: {} mercados vencem com algum vetor de pesos, {} so "
                        + "empatam, {} nunca vencem.",
                contar(lp, VencedoresPotenciais.Situacao.VENCE),
                contar(lp, VencedoresPotenciais.Situacao.SO_EMPATA),
                contar(lp, VencedoresPotenciais.Situacao.NUNCA_VENCE));

        escrever(bracos, rankings, matriz, critic, smaa, lp, candidatos.size());
        log.info("Experimento de pesos concluido. Artefatos em {}", saida.toAbsolutePath());
    }

    /**
     * Le as tres colunas do braco pedido a partir do {@code ranking.csv}.
     *
     * <p>Reconstroi {@code CandidatoMercado} por {@code sintetico}, que preserva
     * os valores informados em vez de deriva-los de uma lista de itens vazia —
     * e o mesmo caminho dos baselines do ADR-006.
     */
    private List<CandidatoMercado> lerMatriz() throws IOException {
        if (!Files.exists(entrada)) {
            throw new IllegalStateException(
                    ("A entrada '%s' nao existe. Este experimento consome o ranking.csv do "
                            + "ExperimentoClasseVsSku, que tem de rodar antes: "
                            + "mvn spring-boot:run -Dspring-boot.run.profiles=experimento")
                            .formatted(entrada.toAbsolutePath()));
        }
        List<String> linhas = Files.readAllLines(entrada, StandardCharsets.UTF_8);
        if (linhas.size() < 2) {
            throw new IllegalStateException("entrada vazia: " + entrada.toAbsolutePath());
        }
        List<String> cabecalho = Csv.dividir(linhas.get(0));
        int iBraco = exigirColuna(cabecalho, "braco");
        int iCnpj = exigirColuna(cabecalho, "cnpj");
        int iNome = exigirColuna(cabecalho, "nome");
        int iCusto = exigirColuna(cabecalho, "custo_cesta");
        int iDist = exigirColuna(cabecalho, "distancia_km");
        int iCompl = exigirColuna(cabecalho, "completude");

        List<CandidatoMercado> candidatos = new ArrayList<>();
        for (int i = 1; i < linhas.size(); i++) {
            if (linhas.get(i).isBlank()) {
                continue;
            }
            List<String> campos = Csv.dividir(linhas.get(i));
            if (!braco.equals(campos.get(iBraco))) {
                continue;
            }
            candidatos.add(CandidatoMercado.sintetico(
                    campos.get(iCnpj), campos.get(iNome), null,
                    new BigDecimal(campos.get(iCusto)),
                    Double.parseDouble(campos.get(iDist)),
                    Double.parseDouble(campos.get(iCompl))));
        }
        if (candidatos.isEmpty()) {
            throw new IllegalStateException(
                    ("Nenhuma linha do braco '%s' em '%s'. Os bracos disponiveis sao os "
                            + "valores da coluna 'braco' daquele arquivo.")
                            .formatted(braco, entrada.toAbsolutePath()));
        }
        return candidatos;
    }

    private static int exigirColuna(List<String> cabecalho, String nome) {
        int indice = cabecalho.indexOf(nome);
        if (indice < 0) {
            throw new IllegalStateException(
                    "coluna '%s' ausente no cabecalho %s".formatted(nome, cabecalho));
        }
        return indice;
    }

    private static long contar(List<VencedoresPotenciais.Resultado> lp,
                               VencedoresPotenciais.Situacao situacao) {
        return lp.stream().filter(r -> r.situacao() == situacao).count();
    }

    private void escrever(List<Braco> bracos, Map<String, List<Avaliacao>> rankings,
                          MatrizDeDecisao matriz, PesosPorCritic critic,
                          Smaa.ResultadoSmaa smaa, List<VencedoresPotenciais.Resultado> lp,
                          int alternativas) throws IOException {
        Files.createDirectories(saida);
        exigirDiretorioDaMesmaConfiguracao(alternativas);

        List<String> pesos = new ArrayList<>();
        pesos.add("braco,procedencia,peso_preco,peso_distancia,peso_completude");
        for (Braco b : bracos) {
            pesos.add("%s,%s,%s,%s,%s".formatted(Csv.escapar(b.nome()),
                    Csv.escapar(b.procedencia()), num(b.pesos().preco(), 6),
                    num(b.pesos().distancia(), 6), num(b.pesos().completude(), 6)));
        }
        Files.write(saida.resolve("pesos.csv"), pesos, StandardCharsets.UTF_8);

        // As correlacoes entre criterios: e o que explica o CRITIC se afastar do
        // desvio-padrao, e sem elas a diferenca entre os dois parece ruido.
        List<String> correlacoes = new ArrayList<>();
        correlacoes.add("criterio_a,criterio_b,pearson_direcao_canonica");
        Criterio[] cs = Criterio.values();
        for (int i = 0; i < cs.length; i++) {
            for (int j = i + 1; j < cs.length; j++) {
                correlacoes.add("%s,%s,%s".formatted(cs[i], cs[j],
                        num(critic.correlacao(matriz, cs[i], cs[j]), 4)));
            }
        }
        Files.write(saida.resolve("correlacoes.csv"), correlacoes, StandardCharsets.UTF_8);

        // Matriz COMPLETA de tau-b entre os bracos, e nao so contra um deles: a
        // pergunta "quanto o metodo muda o ranking" e simetrica, e fixar uma
        // referencia esconderia, por exemplo, que dois metodos objetivos
        // discordam mais entre si do que com o BWM.
        List<String> taus = new ArrayList<>();
        taus.add("braco_a,braco_b,kendall_tau_b,mercados_comuns");
        for (int i = 0; i < bracos.size(); i++) {
            for (int j = i + 1; j < bracos.size(); j++) {
                String a = bracos.get(i).nome();
                String b = bracos.get(j).nome();
                double[] tau = ExperimentoClasseVsSku.kendallTauB(
                        cnpjsDe(rankings.get(a)), cnpjsDe(rankings.get(b)));
                taus.add("%s,%s,%s,%d".formatted(Csv.escapar(a), Csv.escapar(b),
                        num(tau[0], 4), (int) tau[1]));
            }
        }
        Files.write(saida.resolve("tau.csv"), taus, StandardCharsets.UTF_8);

        List<String> aceitabilidade = new ArrayList<>();
        aceitabilidade.add("cnpj,nome,vitorias,b1,peso_central_preco,"
                + "peso_central_distancia,peso_central_completude");
        for (Smaa.Aceitabilidade a : smaa.porMercado()) {
            Pesos p = a.pesoCentral();
            aceitabilidade.add("%s,%s,%d,%s,%s,%s,%s".formatted(a.cnpj(),
                    Csv.escapar(a.nome()), a.vitorias(), num(a.b1(), 6),
                    p == null ? "" : num(p.preco(), 6),
                    p == null ? "" : num(p.distancia(), 6),
                    p == null ? "" : num(p.completude(), 6)));
        }
        Files.write(saida.resolve("smaa.csv"), aceitabilidade, StandardCharsets.UTF_8);

        List<String> lpCsv = new ArrayList<>();
        lpCsv.add("cnpj,nome,margem_maxima,peso_preco,peso_distancia,peso_completude,situacao");
        for (VencedoresPotenciais.Resultado r : lp) {
            lpCsv.add("%s,%s,%s,%s,%s,%s,%s".formatted(r.cnpj(), Csv.escapar(r.nome()),
                    num(r.margem(), 6), num(r.pesos().preco(), 6),
                    num(r.pesos().distancia(), 6), num(r.pesos().completude(), 6),
                    r.situacao()));
        }
        Files.write(saida.resolve("vencedores-lp.csv"), lpCsv, StandardCharsets.UTF_8);

        // Sem nota empatada, a fracao de pares na mesma ordem e (1 + τb) / 2.
        List<String> empates = new ArrayList<>();
        empates.add("braco," + EmpatesDeNota.CABECALHO);
        for (Braco b : bracos) {
            EmpatesDeNota e = EmpatesDeNota.de(rankings.get(b.nome()));
            empates.add("%s,%d,%d,%s".formatted(Csv.escapar(b.nome()), e.mercados(),
                    e.paresVizinhosEmpatados(), num(e.menorDiferenca(), 9)));
        }
        Files.write(saida.resolve("empates.csv"), empates, StandardCharsets.UTF_8);

        Files.writeString(saida.resolve("tabela.md"),
                tabela(bracos, rankings, smaa, alternativas) + tabelaLp(lp),
                StandardCharsets.UTF_8);
        Files.write(saida.resolve("configuracao.csv"), configuracaoEfetiva(alternativas),
                StandardCharsets.UTF_8);
    }

    private static List<String> cnpjsDe(List<Avaliacao> ranking) {
        return ranking.stream().map(a -> a.mercado().cnpj()).toList();
    }

    private String tabela(List<Braco> bracos, Map<String, List<Avaliacao>> rankings,
                          Smaa.ResultadoSmaa smaa, int alternativas) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!-- braco de substituicao '").append(braco).append("', ")
                .append(alternativas).append(" alternativas | pesos sem aparo (p=")
                .append(num(percentilDosPesos, 2)).append("), ranking com p=")
                .append(num(config.percentilCorte(), 2))
                .append(" | SMAA semente ").append(smaa.semente())
                .append(", ").append(smaa.amostras()).append(" amostras -->\n\n");

        sb.append("| braço | preço | distância | completude | 1º colocado |\n");
        sb.append("|---|---|---|---|---|\n");
        for (Braco b : bracos) {
            List<Avaliacao> r = rankings.get(b.nome());
            String primeiro = r.isEmpty() ? "—" : r.get(0).mercado().nome();
            sb.append("| ").append(b.nome())
                    .append(" | ").append(virgula(num(b.pesos().preco(), 3)))
                    .append(" | ").append(virgula(num(b.pesos().distancia(), 3)))
                    .append(" | ").append(virgula(num(b.pesos().completude(), 3)))
                    .append(" | ").append(primeiro).append(" |\n");
        }

        sb.append("\nSMAA — aceitabilidade de 1º lugar (");
        sb.append(smaa.mercadosQueVencemEmAlgumLugar())
                .append(" de ").append(alternativas)
                .append(" mercados vencem em alguma parte do simplex):\n\n");
        sb.append("| mercado | b¹ | peso central (preço · distância · completude) |\n");
        sb.append("|---|---|---|\n");
        for (Smaa.Aceitabilidade a : smaa.porMercado()) {
            if (a.vitorias() == 0) {
                continue;
            }
            Pesos p = a.pesoCentral();
            sb.append("| ").append(a.nome())
                    .append(" | ").append(virgula(num(a.b1() * 100, 1))).append("% | ")
                    .append(virgula(num(p.preco(), 2))).append(" · ")
                    .append(virgula(num(p.distancia(), 2))).append(" · ")
                    .append(virgula(num(p.completude(), 2))).append(" |\n");
        }
        return sb.toString();
    }

    private static String tabelaLp(List<VencedoresPotenciais.Resultado> lp) {
        StringBuilder sb = new StringBuilder();
        sb.append("\nProgramacao linear (sem sorteio): ")
                .append(contar(lp, VencedoresPotenciais.Situacao.VENCE))
                .append(" mercados vencem com algum vetor de pesos, ")
                .append(contar(lp, VencedoresPotenciais.Situacao.SO_EMPATA))
                .append(" so empatam com o vencedor no melhor caso e ")
                .append(contar(lp, VencedoresPotenciais.Situacao.NUNCA_VENCE))
                .append(" nunca vencem:\n\n");
        sb.append("| mercado | maior vantagem | pesos em que ela ocorre (preço · distância · completude) |\n");
        sb.append("|---|---|---|\n");
        for (VencedoresPotenciais.Resultado r : lp) {
            if (r.situacao() == VencedoresPotenciais.Situacao.VENCE) {
                sb.append("| ").append(r.nome()).append(" | ")
                        .append(virgula(num(r.margem(), 4))).append(" | ")
                        .append(virgula(num(r.pesos().preco(), 2))).append(" · ")
                        .append(virgula(num(r.pesos().distancia(), 2))).append(" · ")
                        .append(virgula(num(r.pesos().completude(), 2))).append(" |\n");
            }
        }
        return sb.toString();
    }

    private List<String> configuracaoEfetiva(int alternativas) {
        List<String> linhas = new ArrayList<>();
        linhas.add("parametro,valor");
        linhas.add("entrada," + entrada);
        linhas.add("braco," + braco);
        linhas.add("alternativas," + alternativas);
        linhas.add("percentil-dos-pesos," + num(percentilDosPesos, 4));
        linhas.add("percentil-do-ranking," + num(config.percentilCorte(), 4));
        linhas.add("piso-do-ranking,0.0000");
        linhas.add("smaa-semente," + semente);
        linhas.add("smaa-amostras," + amostras);
        return linhas;
    }

    /** Mesma guarda do outro runner, pela mesma razao. Reusa o diff de la. */
    private void exigirDiretorioDaMesmaConfiguracao(int alternativas) throws IOException {
        Path arquivo = saida.resolve("configuracao.csv");
        if (!Files.exists(arquivo)) {
            if (Files.exists(saida.resolve("pesos.csv"))) {
                throw new IllegalStateException(
                        ("O diretorio '%s' tem artefatos sem configuracao registrada. "
                                + "Passe --mercador.experimento-pesos.saida=<outro> ou "
                                + "apague o diretorio.").formatted(saida.toAbsolutePath()));
            }
            return;
        }
        List<String> divergencias = ExperimentoClasseVsSku.divergencias(
                Files.readAllLines(arquivo, StandardCharsets.UTF_8),
                configuracaoEfetiva(alternativas));
        if (!divergencias.isEmpty()) {
            throw new IllegalStateException(
                    ("O diretorio '%s' tem artefatos de outra configuracao. Divergencias "
                            + "(antes -> agora): %s. Passe "
                            + "--mercador.experimento-pesos.saida=<outro diretorio>.")
                            .formatted(saida.toAbsolutePath(), String.join("; ", divergencias)));
        }
    }

    /** Locale fixo: sem isso a saida muda de ponto para virgula conforme a maquina. */
    private static String num(double valor, int casas) {
        return String.format(Locale.ROOT, "%." + casas + "f", valor);
    }

    private static String virgula(String numero) {
        return numero.replace('.', ',');
    }
}
