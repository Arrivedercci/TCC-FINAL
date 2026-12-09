package br.mercador.experiment;

import br.mercador.basket.application.ResolvedorDeItens;
import br.mercador.recommendation.RecomendacaoProperties;
import br.mercador.recommendation.application.MontadorDeCandidatosService;
import br.mercador.recommendation.domain.Avaliacao;
import br.mercador.recommendation.domain.CandidatoMercado;
import br.mercador.recommendation.domain.ElicitacaoDeReferencia;
import br.mercador.recommendation.domain.MatrizDeDecisao;
import br.mercador.recommendation.domain.Pesos;
import br.mercador.recommendation.domain.PesosPorCritic;
import br.mercador.recommendation.domain.PesosPorDesvioPadrao;
import br.mercador.recommendation.domain.PesosPorEntropia;
import br.mercador.recommendation.domain.PonderacaoObjetiva;
import br.mercador.recommendation.domain.RegraDeImputacao;
import br.mercador.recommendation.domain.Smaa;
import br.mercador.recommendation.domain.VencedoresPotenciais;
import br.mercador.recommendation.domain.WeightedScoring;
import br.mercador.shared.csv.Csv;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Sensibilidade da recomendacao a dois parametros do calculo: o percentil de
 * aparo antes da normalizacao e a regra que estima o preco dos itens que a
 * loja nao vendeu.
 *
 * <pre>
 * mvn spring-boot:run -Dspring-boot.run.profiles=experimento-sensibilidade
 * </pre>
 *
 * <p>Mesma base, mesmos tres bracos e mesmo vetor de pesos do
 * {@link ExperimentoClasseVsSku} — a montagem e a mesma classe,
 * {@link MontagemDosBracos}. Varia-se UM parametro por vez a partir do padrao
 * de producao (percentil {@code mercador.recomendacao.percentil-corte},
 * imputacao pela mediana):
 *
 * <ul>
 *   <li><b>percentil</b>: cada valor de
 *       {@code mercador.experimento-sensibilidade.percentis} (padrao 1.0, 0.95 e
 *       0.90), com a mediana;</li>
 *   <li><b>imputacao</b>: cada regra de
 *       {@code mercador.experimento-sensibilidade.regras} (padrao: todas as de
 *       {@link RegraDeImputacao}), com o percentil de producao.</li>
 * </ul>
 *
 * <p>Para cada cenario e braco: a primeira colocada com o vetor BWM, o τb e o
 * top-6 contra o padrao do mesmo braco, e o τb entre SKU e classe cheia. Para o
 * braco classe cheia, alem disso: a primeira colocada com cada um dos cinco
 * vetores do {@link ExperimentoDePesos}; quais lojas vencem com algum vetor de
 * pesos, por programacao linear ({@link VencedoresPotenciais}); e a
 * aceitabilidade de primeiro lugar de cada uma, pelo {@link Smaa}, com a mesma
 * semente e o mesmo numero de sorteios do experimento de pesos.
 *
 * <h2>Os vetores objetivos sao recalculados em cada cenario, de proposito</h2>
 *
 * <p>Entropia, CRITIC e desvio-padrao sao extraidos da matriz das lojas acima
 * do piso, sem aparo — como no experimento de pesos. O percentil de aparo nao
 * os muda (eles sao medidos sem aparo); a regra de imputacao muda, porque muda
 * o custo das lojas incompletas. Recalcula-los e o que o sistema faria naquele
 * cenario; fixa-los mediria outra coisa.
 */
@Component
@Profile("experimento-sensibilidade")
public class ExperimentoDeSensibilidade implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ExperimentoDeSensibilidade.class);

    private static final List<String> ORDEM = MontagemDosBracos.ORDEM;
    private static final String CHEIA = "cheia";

    private final MontagemDosBracos montagem;
    private final RecomendacaoProperties config;
    private final double latitude;
    private final double longitude;
    private final double raioKm;
    private final String arquivoBracos;
    private final Path saida;
    private final List<Double> percentis;
    private final List<RegraDeImputacao> regras;
    private final long smaaSemente;
    private final int smaaAmostras;

    public ExperimentoDeSensibilidade(
            MontadorDeCandidatosService montador,
            ResolvedorDeItens resolvedor,
            RecomendacaoProperties config,
            JdbcTemplate jdbc,
            @Value("${mercador.experimento.aceitar-base-mista:false}") boolean aceitarBaseMista,
            @Value("${mercador.experimento.latitude:-12.9666632}") double latitude,
            @Value("${mercador.experimento.longitude:-38.4373196}") double longitude,
            @Value("${mercador.experimento.raio-km:3.0}") double raioKm,
            @Value("${mercador.experimento.bracos:seed/experimento-conjunto-aceito-10nov.csv}")
            String arquivoBracos,
            @Value("${mercador.experimento-sensibilidade.saida:resultados/experimento-sensibilidade}")
            String saida,
            @Value("${mercador.experimento-sensibilidade.percentis:1.0,0.95,0.90}")
            String percentis,
            @Value("${mercador.experimento-sensibilidade.regras:"
                    + "MEDIANA,MEDIA,PERCENTIL_25,PERCENTIL_75,MINIMO,MAXIMO,ZERO}")
            String regras,
            @Value("${mercador.experimento-sensibilidade.smaa-semente:20261110}") long smaaSemente,
            @Value("${mercador.experimento-sensibilidade.smaa-amostras:100000}") int smaaAmostras) {
        this.montagem = new MontagemDosBracos(montador, resolvedor, config, jdbc,
                aceitarBaseMista, latitude, longitude, raioKm, arquivoBracos);
        this.config = config;
        this.latitude = latitude;
        this.longitude = longitude;
        this.raioKm = raioKm;
        this.arquivoBracos = arquivoBracos;
        this.saida = Path.of(saida);
        this.percentis = lerPercentis(percentis, config.percentilCorte());
        this.regras = lerRegras(regras);
        this.smaaSemente = smaaSemente;
        this.smaaAmostras = smaaAmostras;
    }

    /** Um cenario: um parametro mudado, o outro no padrao. */
    record Cenario(String fator, String valor, double percentil, RegraDeImputacao regra) {
    }

    /** O que se mede de um braco num cenario. */
    private record PorBraco(String braco, List<Avaliacao> ranking, double tau, int comuns,
                            int top6EmComum, EmpatesDeNota empates) {
    }

    /** O que se mede de um cenario. */
    private record Medicao(Cenario cenario, List<PorBraco> bracos, double tauSkuCheia,
                           Map<String, Pesos> vetores, Map<String, Avaliacao> primeiraPorVetor,
                           List<VencedoresPotenciais.Resultado> vencedores,
                           Smaa.ResultadoSmaa smaa) {
    }

    @Override
    public void run(String... args) throws IOException {
        log.info("Configuracao efetiva: piso de completude {}, percentil de producao {}, "
                        + "percentis {}, regras {}, max-candidatos {}, raio {} km, centro {}/{}, "
                        + "bracos '{}'.",
                num(config.completudeMinima(), 4), num(config.percentilCorte(), 4), percentis,
                regras, config.maxCandidatos(), num(raioKm, 2), num(latitude, 7),
                num(longitude, 7), arquivoBracos);

        List<MontagemDosBracos.Fonte> fontes = montagem.exigirPopulacaoDeclarada();
        var bracos = montagem.lerBracosAjustados();

        // Uma montagem por regra (a imputacao muda o custo), reaproveitada por
        // todos os percentis (o aparo so mexe na pontuacao).
        Map<RegraDeImputacao, Map<String, List<CandidatoMercado>>> porRegra =
                new EnumMap<>(RegraDeImputacao.class);
        for (RegraDeImputacao regra : regras) {
            porRegra.put(regra, montagem.candidatos(bracos, regra));
        }

        Cenario padrao = new Cenario("padrao", "padrao", config.percentilCorte(),
                RegraDeImputacao.MEDIANA);
        Map<String, List<String>> referencia = new LinkedHashMap<>();
        for (String braco : ORDEM) {
            referencia.put(braco, cnpjsDe(ranquear(porRegra.get(RegraDeImputacao.MEDIANA)
                    .get(braco), padrao.percentil(), ElicitacaoDeReferencia.pesos())));
        }

        List<Cenario> cenarios = new ArrayList<>();
        for (double p : percentis) {
            cenarios.add(new Cenario("percentil", num(p, 2), p, RegraDeImputacao.MEDIANA));
        }
        for (RegraDeImputacao regra : regras) {
            cenarios.add(new Cenario("imputacao", regra.name(), config.percentilCorte(), regra));
        }

        List<Medicao> medicoes = new ArrayList<>();
        for (Cenario c : cenarios) {
            medicoes.add(medir(c, porRegra.get(c.regra()), referencia));
            log.info("Cenario {}={}: primeira (cheia, BWM) '{}', lojas que vencem em alguma "
                            + "regiao do espaco de pesos: {}.",
                    c.fator(), c.valor(), nomeDaPrimeira(medicoes.get(medicoes.size() - 1)),
                    vencedores(medicoes.get(medicoes.size() - 1)));
        }

        escrever(medicoes, fontes);
        log.info("Experimento de sensibilidade concluido. Artefatos em {}",
                saida.toAbsolutePath());
    }

    private Medicao medir(Cenario c, Map<String, List<CandidatoMercado>> candidatos,
                          Map<String, List<String>> referencia) {
        Pesos bwm = ElicitacaoDeReferencia.pesos();
        List<PorBraco> bracos = new ArrayList<>();
        Map<String, List<Avaliacao>> rankings = new LinkedHashMap<>();
        for (String braco : ORDEM) {
            List<Avaliacao> ranking = ranquear(candidatos.get(braco), c.percentil(), bwm);
            rankings.put(braco, ranking);
            List<String> ordem = cnpjsDe(ranking);
            List<String> ref = referencia.get(braco);
            double[] tau = ExperimentoClasseVsSku.kendallTauB(ref, ordem);
            Set<String> top6 = new HashSet<>(ordem.subList(0, Math.min(6, ordem.size())));
            int emComum = (int) ref.subList(0, Math.min(6, ref.size())).stream()
                    .filter(top6::contains).count();
            bracos.add(new PorBraco(braco, ranking, tau[0], (int) tau[1], emComum,
                    EmpatesDeNota.de(ranking)));
        }
        double tauSkuCheia = ExperimentoClasseVsSku.kendallTauB(
                cnpjsDe(rankings.get(ORDEM.get(0))), cnpjsDe(rankings.get(CHEIA)))[0];

        // Classe cheia: os cinco vetores, a programacao linear e o SMAA.
        List<CandidatoMercado> cheia = candidatos.get(CHEIA);
        List<CandidatoMercado> acimaDoPiso = cheia.stream()
                .filter(m -> m.completude() >= config.completudeMinima()).toList();
        var matriz = MatrizDeDecisao.de(acimaDoPiso, MatrizDeDecisao.SEM_APARO);
        Map<String, Pesos> vetores = new LinkedHashMap<>();
        vetores.put("Baseline", Pesos.padrao());
        vetores.put("BWM", bwm);
        for (PonderacaoObjetiva metodo : List.of(
                new PesosPorEntropia(), new PesosPorCritic(), new PesosPorDesvioPadrao())) {
            vetores.put(metodo.nome(), metodo.pesos(matriz));
        }
        Map<String, Avaliacao> primeiraPorVetor = new LinkedHashMap<>();
        for (var v : vetores.entrySet()) {
            List<Avaliacao> r = ranquear(cheia, c.percentil(), v.getValue());
            primeiraPorVetor.put(v.getKey(), r.isEmpty() ? null : r.get(0));
        }
        var motor = new WeightedScoring(c.percentil(), config.completudeMinima());
        var vencedores = new VencedoresPotenciais(motor).analisar(cheia);
        var smaa = new Smaa(smaaSemente, smaaAmostras).analisar(cheia, motor);

        return new Medicao(c, bracos, tauSkuCheia, vetores, primeiraPorVetor, vencedores, smaa);
    }

    private List<Avaliacao> ranquear(List<CandidatoMercado> candidatos, double percentil,
                                     Pesos pesos) {
        return new WeightedScoring(percentil, config.completudeMinima())
                .ranquear(candidatos, pesos);
    }

    private void escrever(List<Medicao> medicoes, List<MontagemDosBracos.Fonte> fontes)
            throws IOException {
        Files.createDirectories(saida);
        exigirDiretorioDaMesmaConfiguracao();

        List<String> linhas = new ArrayList<>();
        linhas.add("fator,valor,braco,acima_do_piso,primeira_cnpj,primeira_nome,"
                + "primeira_custo,primeira_completude,kendall_tau_b_vs_padrao,mercados_comuns,"
                + "top6_em_comum_com_padrao,tau_sku_vs_cheia,notas_empatadas");
        for (Medicao m : medicoes) {
            for (PorBraco b : m.bracos()) {
                Avaliacao primeira = b.ranking().isEmpty() ? null : b.ranking().get(0);
                linhas.add("%s,%s,%s,%d,%s,%s,%s,%s,%s,%d,%d,%s,%d".formatted(
                        m.cenario().fator(), m.cenario().valor(), b.braco(), b.ranking().size(),
                        primeira == null ? "" : primeira.mercado().cnpj(),
                        primeira == null ? "" : Csv.escapar(primeira.mercado().nome()),
                        primeira == null ? "" : primeira.mercado().custoCesta().toPlainString(),
                        primeira == null ? "" : num(primeira.mercado().completude(), 4),
                        num(b.tau(), 4), b.comuns(), b.top6EmComum(),
                        num(m.tauSkuCheia(), 4), b.empates().paresVizinhosEmpatados()));
            }
        }
        Files.write(saida.resolve("sensibilidade.csv"), linhas, StandardCharsets.UTF_8);

        List<String> porVetor = new ArrayList<>();
        porVetor.add("fator,valor,vetor,peso_preco,peso_distancia,peso_completude,"
                + "primeira_cnpj,primeira_nome");
        for (Medicao m : medicoes) {
            for (var v : m.vetores().entrySet()) {
                Avaliacao a = m.primeiraPorVetor().get(v.getKey());
                porVetor.add("%s,%s,%s,%s,%s,%s,%s,%s".formatted(m.cenario().fator(),
                        m.cenario().valor(), Csv.escapar(v.getKey()),
                        num(v.getValue().preco(), 6), num(v.getValue().distancia(), 6),
                        num(v.getValue().completude(), 6),
                        a == null ? "" : a.mercado().cnpj(),
                        a == null ? "" : Csv.escapar(a.mercado().nome())));
            }
        }
        Files.write(saida.resolve("vencedores-por-vetor.csv"), porVetor, StandardCharsets.UTF_8);

        List<String> lp = new ArrayList<>();
        lp.add("fator,valor,cnpj,nome,margem_maxima,peso_preco,peso_distancia,"
                + "peso_completude,situacao");
        for (Medicao m : medicoes) {
            for (var r : m.vencedores()) {
                lp.add("%s,%s,%s,%s,%s,%s,%s,%s,%s".formatted(m.cenario().fator(),
                        m.cenario().valor(), r.cnpj(), Csv.escapar(r.nome()),
                        num(r.margem(), 6), num(r.pesos().preco(), 6),
                        num(r.pesos().distancia(), 6), num(r.pesos().completude(), 6),
                        r.situacao()));
            }
        }
        Files.write(saida.resolve("vencedores-lp.csv"), lp, StandardCharsets.UTF_8);

        List<String> smaa = new ArrayList<>();
        smaa.add("fator,valor,cnpj,nome,vitorias,b1");
        for (Medicao m : medicoes) {
            for (var a : m.smaa().porMercado()) {
                if (a.vitorias() > 0) {
                    smaa.add("%s,%s,%s,%s,%d,%s".formatted(m.cenario().fator(),
                            m.cenario().valor(), a.cnpj(), Csv.escapar(a.nome()),
                            a.vitorias(), num(a.b1(), 6)));
                }
            }
        }
        Files.write(saida.resolve("smaa.csv"), smaa, StandardCharsets.UTF_8);

        Files.writeString(saida.resolve("tabela.md"), tabela(medicoes, fontes),
                StandardCharsets.UTF_8);
        Files.write(saida.resolve("configuracao.csv"), configuracaoEfetiva(),
                StandardCharsets.UTF_8);
    }

    private String tabela(List<Medicao> medicoes, List<MontagemDosBracos.Fonte> fontes) {
        StringBuilder sb = new StringBuilder("<!-- ");
        for (int i = 0; i < fontes.size(); i++) {
            MontagemDosBracos.Fonte f = fontes.get(i);
            sb.append(i == 0 ? "" : " + ").append(f.nome()).append(" (")
                    .append(f.mercados()).append(" mercados, ")
                    .append(f.observacoes()).append(" observacoes)");
        }
        sb.append(" | piso ").append(virgula(num(config.completudeMinima(), 2)))
                .append(" | percentil de producao ")
                .append(virgula(num(config.percentilCorte(), 2))).append(" -->\n\n");

        sb.append("| fator | valor | 1ª SKU | 1ª duas marcas | 1ª classe cheia | "
                + "menor τb vs padrão | τb SKU × cheia | "
                + "vencem com algum vetor, por PL (aceitabilidade SMAA) |\n");
        sb.append("|---|---|---|---|---|---|---|---|\n");
        for (Medicao m : medicoes) {
            double menorTau = m.bracos().stream().mapToDouble(PorBraco::tau)
                    .min().orElse(Double.NaN);
            sb.append("| ").append(m.cenario().fator())
                    .append(" | ").append(virgula(m.cenario().valor()));
            for (PorBraco b : m.bracos()) {
                sb.append(" | ").append(b.ranking().isEmpty() ? "—"
                        : b.ranking().get(0).mercado().nome());
            }
            sb.append(" | ").append(virgula(num(menorTau, 3)))
                    .append(" | ").append(virgula(num(m.tauSkuCheia(), 3)))
                    .append(" | ").append(vencedores(m)).append(" |\n");
        }

        sb.append("\nPrimeira colocada na classe cheia por vetor de pesos:\n\n");
        List<String> nomesVetores = new ArrayList<>(medicoes.get(0).vetores().keySet());
        sb.append("| fator | valor | ").append(String.join(" | ", nomesVetores)).append(" |\n");
        sb.append("|---|---|").append("---|".repeat(nomesVetores.size())).append('\n');
        for (Medicao m : medicoes) {
            sb.append("| ").append(m.cenario().fator()).append(" | ")
                    .append(virgula(m.cenario().valor()));
            for (String v : nomesVetores) {
                Avaliacao a = m.primeiraPorVetor().get(v);
                sb.append(" | ").append(a == null ? "—" : a.mercado().nome());
            }
            sb.append(" |\n");
        }
        return sb.toString();
    }

    /**
     * As lojas que a programacao linear diz vencerem com algum vetor, cada uma
     * com a aceitabilidade que o SMAA estimou para ela.
     */
    private static String vencedores(Medicao m) {
        List<String> partes = new ArrayList<>();
        for (var r : m.vencedores()) {
            if (r.situacao() == VencedoresPotenciais.Situacao.VENCE) {
                double b1 = m.smaa().porMercado().stream()
                        .filter(a -> a.cnpj().equals(r.cnpj()))
                        .mapToDouble(Smaa.Aceitabilidade::b1).findFirst().orElse(0.0);
                partes.add(r.nome() + " (" + virgula(num(b1 * 100, 1)) + "%)");
            }
        }
        return String.join("; ", partes);
    }

    private static String nomeDaPrimeira(Medicao m) {
        Avaliacao a = m.primeiraPorVetor().get("BWM");
        return a == null ? "—" : a.mercado().nome();
    }

    private List<String> configuracaoEfetiva() {
        var pesos = ElicitacaoDeReferencia.pesos();
        List<String> linhas = new ArrayList<>();
        linhas.add("parametro,valor");
        linhas.add("bracos," + arquivoBracos);
        linhas.add("latitude," + num(latitude, 7));
        linhas.add("longitude," + num(longitude, 7));
        linhas.add("raio-km," + num(raioKm, 3));
        linhas.add("completude-minima," + num(config.completudeMinima(), 4));
        linhas.add("percentil-de-producao," + num(config.percentilCorte(), 4));
        linhas.add("percentis," + String.join(" ",
                percentis.stream().map(p -> num(p, 4)).toList()));
        linhas.add("regras," + String.join(" ", regras.stream().map(Enum::name).toList()));
        linhas.add("smaa-semente," + smaaSemente);
        linhas.add("smaa-amostras," + smaaAmostras);
        linhas.add("max-candidatos," + config.maxCandidatos());
        linhas.add("municipio-ibge," + config.municipioIbgePadrao());
        linhas.add("idade-maxima-horas," + num(config.idadeMaximaHoras(), 1));
        linhas.add("peso-preco," + num(pesos.preco(), 6));
        linhas.add("peso-distancia," + num(pesos.distancia(), 6));
        linhas.add("peso-completude," + num(pesos.completude(), 6));
        return linhas;
    }

    /** Mesma guarda dos outros runners, pela mesma razao. Reusa o diff de la. */
    private void exigirDiretorioDaMesmaConfiguracao() throws IOException {
        Path arquivo = saida.resolve("configuracao.csv");
        if (!Files.exists(arquivo)) {
            if (Files.exists(saida.resolve("sensibilidade.csv"))) {
                throw new IllegalStateException(
                        ("O diretorio '%s' tem artefatos sem configuracao registrada. "
                                + "Passe --mercador.experimento-sensibilidade.saida=<outro> ou "
                                + "apague o diretorio.").formatted(saida.toAbsolutePath()));
            }
            return;
        }
        List<String> divergencias = ExperimentoClasseVsSku.divergencias(
                Files.readAllLines(arquivo, StandardCharsets.UTF_8), configuracaoEfetiva());
        if (!divergencias.isEmpty()) {
            throw new IllegalStateException(
                    ("O diretorio '%s' tem artefatos de outra configuracao. Divergencias "
                            + "(antes -> agora): %s. Passe "
                            + "--mercador.experimento-sensibilidade.saida=<outro diretorio>.")
                            .formatted(saida.toAbsolutePath(), String.join("; ", divergencias)));
        }
    }

    /**
     * Os percentis pedidos, com o de producao incluido: sem ele nao ha linha de
     * referencia na tabela, e o τb contra o padrao fica sem o seu 1,000.
     */
    static List<Double> lerPercentis(String texto, double producao) {
        List<Double> lista = new ArrayList<>();
        for (String parte : texto.split(",")) {
            if (parte.isBlank()) {
                continue;
            }
            double p = Double.parseDouble(parte.trim());
            if (p <= 0 || p > 1) {
                throw new IllegalArgumentException("percentil fora de (0,1]: " + p);
            }
            if (lista.stream().noneMatch(x -> Math.abs(x - p) < 1e-12)) {
                lista.add(p);
            }
        }
        if (lista.stream().noneMatch(x -> Math.abs(x - producao) < 1e-12)) {
            lista.add(producao);
        }
        lista.sort(java.util.Comparator.reverseOrder());
        return List.copyOf(lista);
    }

    /** As regras pedidas, com a mediana sempre incluida (ela e a referencia). */
    static List<RegraDeImputacao> lerRegras(String texto) {
        List<RegraDeImputacao> lista = new ArrayList<>();
        lista.add(RegraDeImputacao.MEDIANA);
        for (String parte : texto.split(",")) {
            if (parte.isBlank()) {
                continue;
            }
            RegraDeImputacao regra = RegraDeImputacao.valueOf(
                    parte.trim().toUpperCase(Locale.ROOT));
            if (!lista.contains(regra)) {
                lista.add(regra);
            }
        }
        return List.copyOf(lista);
    }

    private static List<String> cnpjsDe(List<Avaliacao> ranking) {
        return ranking.stream().map(a -> a.mercado().cnpj()).toList();
    }

    /** Locale fixo: sem isso a saida muda de ponto para virgula conforme a maquina. */
    private static String num(double valor, int casas) {
        return String.format(Locale.ROOT, "%." + casas + "f", valor);
    }

    private static String virgula(String numero) {
        return numero.replace('.', ',');
    }
}
