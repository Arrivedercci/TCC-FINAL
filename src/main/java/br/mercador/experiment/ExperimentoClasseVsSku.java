package br.mercador.experiment;

import br.mercador.basket.application.ResolvedorDeItens;
import br.mercador.recommendation.RecomendacaoProperties;
import br.mercador.recommendation.application.MontadorDeCandidatosService;
import br.mercador.recommendation.domain.Avaliacao;
import br.mercador.recommendation.domain.CandidatoMercado;
import br.mercador.recommendation.domain.ElicitacaoDeReferencia;
import br.mercador.recommendation.domain.RegraDeImputacao;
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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * O experimento da ADR-013 9: analise de sensibilidade a tolerancia de
 * substituicao de marca, em tres bracos sobre a MESMA base e a MESMA cesta.
 *
 * <pre>
 * mvn spring-boot:run -Dspring-boot.run.profiles=experimento \
 *   -Dspring-boot.run.arguments="--mercador.recomendacao.max-candidatos=500"
 * </pre>
 *
 * <p>Sobre o censo de 10/11 (9 classes, 130 mercados), o perfil
 * {@code experimento-nov} troca arquivo de bracos, centro, saida e teto de
 * candidatos de uma vez: {@code -Dspring-boot.run.profiles=experimento,experimento-nov}.
 *
 * <p>O {@code max-candidatos} tem de ser maior que o numero de mercados da
 * base, senao o pre-filtro geografico devolve so os N mais proximos e os tres
 * bracos sao medidos sobre um recorte, nao sobre a regiao. O padrao de producao
 * e 50; a base do censo de 30/09 tem 102 mercados. O runner registra no log
 * quantos entraram, para o numero da monografia nunca sair de um recorte
 * silencioso.
 *
 * <h2>Conjunto aceito fixo por braco (ADR-013 9)</h2>
 *
 * <p>A restricao por marca e recurso de produto, nao variavel livre: se cada
 * usuario aceitar marcas diferentes, o ranking varia e nao ha o que comparar.
 * Os tres bracos sao POLITICAS DECLARADAS, e por isso o conjunto aceito de cada
 * um esta FIXADO em {@code seed/experimento-conjunto-aceito.csv} em vez de ser
 * recalculado aqui. A regra que gerou o braco de duas marcas — "as 2 marcas
 * presentes no maior numero de mercados, desempatando pelo menor GTIN" — esta
 * declarada na ADR-013 9; o arquivo e o registro auditavel dela, e congelar o
 * resultado e o que mantem o experimento reproduzivel quando a base crescer.
 *
 * <h2>Determinismo</h2>
 *
 * <p>Nada aqui sorteia, e as duas fontes de instabilidade estao fechadas: o
 * desempate do ranking e por CNPJ ({@link WeightedScoring}) e o desempate entre
 * marcas de preco igual e por data e depois por GTIN (no leitor de precos).
 * Resta uma, declarada: {@code idade_horas} e calculado com {@code now()} no
 * refresh das views materializadas, logo a janela de frescor se mexe com o
 * calendario. Enquanto a base inteira couber na janela — 2160 h cobrem o censo
 * com folga — o resultado nao muda. Fixar uma data-base de referencia continua
 * pendente (ADR-005).
 */
@Component
@Profile("experimento")
public class ExperimentoClasseVsSku implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ExperimentoClasseVsSku.class);


    /** Ordem de exibicao, e tambem o braco de referencia: o primeiro. */
    private static final List<String> ORDEM = MontagemDosBracos.ORDEM;
    private static final Map<String, String> TITULO = Map.of(
            "sku", "SKU único",
            "classe2", "classe restrita a 2",
            "cheia", "classe cheia");

    private final MontagemDosBracos montagem;
    private final RecomendacaoProperties config;
    private final double latitude;
    private final double longitude;
    private final double raioKm;
    private final Path saida;
    private final String arquivoBracos;

    public ExperimentoClasseVsSku(
            MontadorDeCandidatosService montador,
            ResolvedorDeItens resolvedor,
            RecomendacaoProperties config,
            JdbcTemplate jdbc,
            @Value("${mercador.experimento.aceitar-base-mista:false}") boolean aceitarBaseMista,
            // O centro a partir do qual os 3 km foram levantados (Imbui). Nao e
            // a localizacao de ninguem: e o endereco da propria base.
            @Value("${mercador.experimento.latitude:-12.9666632}") double latitude,
            @Value("${mercador.experimento.longitude:-38.4373196}") double longitude,
            @Value("${mercador.experimento.raio-km:3.0}") double raioKm,
            @Value("${mercador.experimento.saida:resultados/experimento-classe-10nov}") String saida,
            // Um arquivo de bracos por base: o conjunto aceito e congelado
            // sobre a populacao que ele descreve (30/09 ou 10/11).
            @Value("${mercador.experimento.bracos:seed/experimento-conjunto-aceito-10nov.csv}")
            String arquivoBracos) {
        this.montagem = new MontagemDosBracos(montador, resolvedor, config, jdbc,
                aceitarBaseMista, latitude, longitude, raioKm, arquivoBracos);
        this.config = config;
        this.latitude = latitude;
        this.longitude = longitude;
        this.raioKm = raioKm;
        this.saida = Path.of(saida);
        this.arquivoBracos = arquivoBracos;
    }

    /** O que se mede em cada braco. */
    private record Medida(String braco, int nMercados, int cestaCompleta, double completudeMedia,
                          int acimaDoPiso, double tau, int comuns, int top6Saem,
                          int top6TrocamPosicao, List<Avaliacao> ranking,
                          List<CandidatoMercado> candidatos) {
    }

    @Override
    public void run(String... args) throws IOException {
        // PRIMEIRA coisa que sai no log, e a razao e um erro que aconteceu: uma
        // rodada de sensibilidade foi lancada com
        // `-Dmercador.recomendacao.completude-minima=0.0` na linha do mvn, que
        // define a propriedade na JVM DO MAVEN — e o spring-boot:run bifurca
        // outra JVM, entao ela nunca chegou na aplicacao. O experimento rodou,
        // escreveu artefatos e PARECIA resultado; so a conferencia dos numeros
        // contra a rodada anterior revelou que nada havia mudado.
        //
        // A forma correta e `-Dspring-boot.run.arguments="--chave=valor"`. Mas a
        // licao nao e a sintaxe: e que um runner que nao diz com que parametros
        // rodou transforma override silenciosamente ignorado em resultado falso.
        log.info("Configuracao efetiva: piso de completude {}, percentil de corte {}, "
                        + "max-candidatos {}, raio {} km, centro {}/{}, bracos '{}'.",
                num(config.completudeMinima(), 4), num(config.percentilCorte(), 4),
                config.maxCandidatos(), num(raioKm, 2),
                num(latitude, 7), num(longitude, 7), arquivoBracos);

        List<MontagemDosBracos.Fonte> fontes = montagem.exigirPopulacaoDeclarada();
        Map<String, Map<String, Set<Long>>> bracos = montagem.lerBracosAjustados();
        var motor = new WeightedScoring(config.percentilCorte(), config.completudeMinima());
        var pesos = ElicitacaoDeReferencia.pesos();

        Map<String, List<CandidatoMercado>> candidatos =
                montagem.candidatos(bracos, RegraDeImputacao.MEDIANA);
        Map<String, List<Avaliacao>> rankings = new LinkedHashMap<>();
        for (String braco : ORDEM) {
            rankings.put(braco, motor.ranquear(candidatos.get(braco), pesos));
        }

        List<String> referencia = cnpjsDe(rankings.get(ORDEM.get(0)));
        List<Medida> medidas = new ArrayList<>();
        for (String braco : ORDEM) {
            medidas.add(medir(braco, candidatos.get(braco), rankings.get(braco), referencia));
        }

        escrever(medidas, bracos, fontes);
        log.info("Experimento concluido. Artefatos em {}", saida.toAbsolutePath());
    }

    private Medida medir(String braco, List<CandidatoMercado> cands,
                         List<Avaliacao> ranking, List<String> referencia) {
        int completos = (int) cands.stream().filter(c -> c.completude() >= 1.0 - 1e-12).count();
        double media = cands.isEmpty() ? 0
                : cands.stream().mapToDouble(CandidatoMercado::completude).average().orElse(0);
        int acima = (int) cands.stream()
                .filter(c -> c.completude() >= config.completudeMinima()).count();

        List<String> ordem = cnpjsDe(ranking);
        double[] tau = kendallTauB(referencia, ordem);

        // "Quantos dos 6 primeiros mudam" tem duas leituras, e as duas
        // interessam: quantos SAEM do top-6, e quantos trocam de posicao dentro
        // dele. A primeira mede substituicao de recomendacao; a segunda, a
        // reordenacao que o usuario ve mesmo quando o conjunto e o mesmo.
        Set<String> top6Ref = new LinkedHashSet<>(referencia.subList(0, Math.min(6, referencia.size())));
        List<String> top6 = ordem.subList(0, Math.min(6, ordem.size()));
        int saem = (int) top6Ref.stream().filter(c -> !top6.contains(c)).count();
        int trocam = 0;
        for (int i = 0; i < Math.min(top6.size(), top6Ref.size()); i++) {
            if (!referencia.get(i).equals(top6.get(i))) {
                trocam++;
            }
        }
        return new Medida(braco, cands.size(), completos, media, acima,
                tau[0], (int) tau[1], saem, trocam, ranking, cands);
    }

    /**
     * Kendall tau-b sobre os mercados ranqueados nos DOIS bracos.
     *
     * <p>A intersecao importa: relaxar para classe faz mercados passarem a
     * atingir o piso, e comparar ordens de conjuntos diferentes de tamanhos
     * diferentes nao mede reordenacao, mede inclusao. O N comum vai no
     * relatorio junto com o tau, porque um tau sobre poucos pares diz pouco.
     */
    static double[] kendallTauB(List<String> a, List<String> b) {
        Map<String, Integer> posicaoA = new LinkedHashMap<>();
        for (int i = 0; i < a.size(); i++) {
            posicaoA.put(a.get(i), i);
        }
        Map<String, Integer> posicaoB = new LinkedHashMap<>();
        for (int i = 0; i < b.size(); i++) {
            posicaoB.put(b.get(i), i);
        }
        List<String> comuns = a.stream().filter(posicaoB::containsKey).toList();
        if (comuns.size() < 2) {
            return new double[]{Double.NaN, comuns.size()};
        }
        long concordantes = 0;
        long discordantes = 0;
        for (int i = 0; i < comuns.size(); i++) {
            for (int j = i + 1; j < comuns.size(); j++) {
                String x = comuns.get(i);
                String y = comuns.get(j);
                int sinal = Integer.signum(posicaoA.get(x) - posicaoA.get(y))
                        * Integer.signum(posicaoB.get(x) - posicaoB.get(y));
                if (sinal > 0) {
                    concordantes++;
                } else if (sinal < 0) {
                    discordantes++;
                }
            }
        }
        long pares = concordantes + discordantes;
        return new double[]{pares == 0 ? Double.NaN
                : (double) (concordantes - discordantes) / pares, comuns.size()};
    }

    private static List<String> cnpjsDe(List<Avaliacao> ranking) {
        return ranking.stream().map(a -> a.mercado().cnpj()).toList();
    }




    private void escrever(List<Medida> medidas, Map<String, Map<String, Set<Long>>> bracos,
                          List<MontagemDosBracos.Fonte> fontes) throws IOException {
        Files.createDirectories(saida);
        exigirDiretorioDaMesmaConfiguracao();

        // O artefato tem de dizer sobre QUAL populacao ele fala. Sem isto, dois
        // CSVs identicos na forma podem ser de bases diferentes.
        List<String> populacao = new ArrayList<>();
        populacao.add("fonte,observacoes,mercados,gtins");
        for (MontagemDosBracos.Fonte f : fontes) {
            populacao.add("%s,%d,%d,%d".formatted(
                    Csv.escapar(f.nome()), f.observacoes(), f.mercados(), f.gtins()));
        }
        Files.write(saida.resolve("populacao.csv"), populacao, StandardCharsets.UTF_8);

        List<String> resumo = new ArrayList<>();
        resumo.add("braco,n_mercados,cesta_completa,completude_media,acima_do_piso,"
                + "kendall_tau_b_vs_sku,mercados_comuns,top6_saem,top6_trocam_posicao");
        for (Medida m : medidas) {
            resumo.add("%s,%d,%d,%s,%d,%s,%d,%d,%d".formatted(m.braco(), m.nMercados(),
                    m.cestaCompleta(), num(m.completudeMedia(), 4), m.acimaDoPiso(),
                    num(m.tau(), 4), m.comuns(), m.top6Saem(), m.top6TrocamPosicao()));
        }
        Files.write(saida.resolve("bracos.csv"), resumo, StandardCharsets.UTF_8);

        List<String> ranking = new ArrayList<>();
        ranking.add("braco,posicao,cnpj,nome,custo_cesta,distancia_km,completude,score");
        for (Medida m : medidas) {
            int posicao = 1;
            for (Avaliacao a : m.ranking()) {
                var c = a.mercado();
                ranking.add("%s,%d,%s,%s,%s,%s,%s,%s".formatted(m.braco(), posicao++, c.cnpj(),
                        Csv.escapar(c.nome()), c.custoCesta().toPlainString(),
                        num(c.distanciaKm(), 4), num(c.completude(), 4), num(a.score(), 6)));
            }
        }
        Files.write(saida.resolve("ranking.csv"), ranking, StandardCharsets.UTF_8);

        // Se houver nota empatada, o τb deixa de equivaler a "(1 + τb) / 2 dos
        // pares na mesma ordem", que e como o texto o le. Ver EmpatesDeNota.
        List<String> empates = new ArrayList<>();
        empates.add("braco," + EmpatesDeNota.CABECALHO);
        for (Medida m : medidas) {
            EmpatesDeNota e = EmpatesDeNota.de(m.ranking());
            empates.add("%s,%d,%d,%s".formatted(m.braco(), e.mercados(),
                    e.paresVizinhosEmpatados(), num(e.menorDiferenca(), 9)));
        }
        Files.write(saida.resolve("empates.csv"), empates, StandardCharsets.UTF_8);

        List<String> aceitos = new ArrayList<>();
        aceitos.add("braco,chave_do_item,gtin");
        for (String braco : ORDEM) {
            for (var e : bracos.get(braco).entrySet()) {
                for (Long gtin : new java.util.TreeSet<>(e.getValue())) {
                    aceitos.add("%s,%s,%d".formatted(braco, e.getKey(), gtin));
                }
            }
        }
        Files.write(saida.resolve("conjunto-aceito.csv"), aceitos, StandardCharsets.UTF_8);

        Files.writeString(saida.resolve("tabela.md"),
                cabecalho(fontes) + tabela(medidas), StandardCharsets.UTF_8);
        Files.write(saida.resolve("configuracao.csv"), configuracaoEfetiva(),
                StandardCharsets.UTF_8);
    }

    /**
     * Os parametros que mudam o resultado, em ordem estavel.
     *
     * <p>Grava-se junto com os artefatos porque dois {@code bracos.csv} iguais
     * na forma podem ter saido de configuracoes diferentes — e ai um deles e
     * resultado e o outro e sensibilidade, sem nada no arquivo que diga qual.
     * E a mesma razao do {@code populacao.csv}, um nivel acima: o artefato tem
     * de dizer sobre o que ele fala.
     */
    private List<String> configuracaoEfetiva() {
        var pesos = ElicitacaoDeReferencia.pesos();
        List<String> linhas = new ArrayList<>();
        linhas.add("parametro,valor");
        linhas.add("bracos," + arquivoBracos);
        linhas.add("latitude," + num(latitude, 7));
        linhas.add("longitude," + num(longitude, 7));
        linhas.add("raio-km," + num(raioKm, 3));
        linhas.add("completude-minima," + num(config.completudeMinima(), 4));
        linhas.add("percentil-corte," + num(config.percentilCorte(), 4));
        linhas.add("max-candidatos," + config.maxCandidatos());
        linhas.add("municipio-ibge," + config.municipioIbgePadrao());
        linhas.add("idade-maxima-horas," + num(config.idadeMaximaHoras(), 1));
        linhas.add("peso-preco," + num(pesos.preco(), 6));
        linhas.add("peso-distancia," + num(pesos.distancia(), 6));
        linhas.add("peso-completude," + num(pesos.completude(), 6));
        return linhas;
    }

    /**
     * Recusa escrever num diretorio que ja tem artefatos de OUTRA configuracao.
     *
     * <p>Sem isto, uma rodada de sensibilidade apaga a canonica: o diretorio de
     * saida nao depende dos parametros, e {@code tabela.md} e o numero que vai
     * para a monografia. Na vez em que o erro aconteceu os artefatos canonicos
     * sobreviveram por acidente — justamente porque o override nao pegou e a
     * configuracao foi a mesma.
     *
     * <p>Recusar em vez de renomear a saida automaticamente: nome derivado de
     * parametro fica ilegivel com nove parametros, e esconde a decisao. Quem
     * quer a segunda rodada diz onde ela vai.
     */
    private void exigirDiretorioDaMesmaConfiguracao() throws IOException {
        Path arquivo = saida.resolve("configuracao.csv");
        if (!Files.exists(arquivo)) {
            // CASO DE TRANSICAO, e e o mais perigoso dos dois. Um diretorio com
            // artefatos mas SEM configuracao.csv veio de uma versao do runner
            // que nao registrava parametro nenhum — entao nao ha como saber se
            // a rodada de agora e a mesma coisa ou outra. Recusar e a unica
            // resposta honesta: o `tabela.md` que esta ali pode ser o numero da
            // monografia, e a alternativa e sobrescreve-lo no escuro.
            //
            // Vale exatamente uma vez por diretorio: depois desta rodada o
            // arquivo existe e a comparacao passa a ser por valor.
            if (Files.exists(saida.resolve("bracos.csv"))) {
                throw new IllegalStateException(
                        ("O diretorio '%s' tem artefatos de uma versao anterior do runner, "
                                + "que nao registrava a configuracao usada — nao da para "
                                + "saber se eles sao desta mesma configuracao. Se eles forem "
                                + "o resultado canonico, passe "
                                + "--mercador.experimento.saida=<outro diretorio> para esta "
                                + "rodada. Se puderem ser substituidos, apague o diretorio.")
                                .formatted(saida.toAbsolutePath()));
            }
            return;
        }
        List<String> divergencias = divergencias(
                Files.readAllLines(arquivo, StandardCharsets.UTF_8), configuracaoEfetiva());
        if (divergencias.isEmpty()) {
            return;
        }
        throw new IllegalStateException(
                ("O diretorio '%s' tem artefatos de outra configuracao, e sobrescreve-los "
                        + "apagaria o resultado anterior. Divergencias (antes -> agora): %s. "
                        + "Passe --mercador.experimento.saida=<outro diretorio> para esta "
                        + "rodada, ou apague o diretorio se ela deve substituir a anterior.")
                        .formatted(saida.toAbsolutePath(), String.join("; ", divergencias)));
    }

    /**
     * As linhas que mudaram entre duas configuracoes, como "chave: antes -> agora".
     *
     * <p>Estatico e sem IO para poder ser testado sem subir banco: e a parte que
     * tem logica, e o resto e leitura de arquivo.
     */
    static List<String> divergencias(List<String> antes, List<String> agora) {
        Map<String, String> mapaAntes = mapear(antes);
        Map<String, String> mapaAgora = mapear(agora);
        // `mudancas` e nao `saida`: a classe tem um campo `saida` que e o
        // diretorio, e um local com o mesmo nome num metodo estatico so serve
        // para o proximo leitor hesitar.
        List<String> mudancas = new ArrayList<>();
        Set<String> chaves = new LinkedHashSet<>(mapaAgora.keySet());
        chaves.addAll(mapaAntes.keySet());
        for (String chave : chaves) {
            String a = mapaAntes.get(chave);
            String b = mapaAgora.get(chave);
            if (!java.util.Objects.equals(a, b)) {
                mudancas.add("%s: %s -> %s".formatted(chave,
                        a == null ? "(ausente)" : a, b == null ? "(ausente)" : b));
            }
        }
        return mudancas;
    }

    private static Map<String, String> mapear(List<String> linhas) {
        Map<String, String> mapa = new LinkedHashMap<>();
        for (String linha : linhas) {
            if (linha.isBlank() || linha.startsWith("parametro,")) {
                continue;
            }
            int virgula = linha.indexOf(',');
            if (virgula > 0) {
                mapa.put(linha.substring(0, virgula), linha.substring(virgula + 1));
            }
        }
        return mapa;
    }

    /** Diz de que coleta saiu a tabela, dentro da propria tabela. */
    private String cabecalho(List<MontagemDosBracos.Fonte> fontes) {
        StringBuilder sb = new StringBuilder("<!-- ");
        for (int i = 0; i < fontes.size(); i++) {
            MontagemDosBracos.Fonte f = fontes.get(i);
            sb.append(i == 0 ? "" : " + ").append(f.nome())
                    .append(" (").append(f.mercados()).append(" mercados, ")
                    .append(f.observacoes()).append(" observacoes)");
        }
        // O piso entra no cabecalho porque ele muda o N de cada braco, e duas
        // tabelas com o mesmo cabecalho de populacao e pisos diferentes nao se
        // comparam linha a linha.
        sb.append(" | piso de completude ").append(virgula(num(config.completudeMinima(), 2)));
        return sb.append(" -->\n\n").toString();
    }

    private String tabela(List<Medida> m) {
        StringBuilder sb = new StringBuilder();
        sb.append("| | ").append(String.join(" | ",
                m.stream().map(x -> TITULO.get(x.braco())).toList())).append(" |\n");
        sb.append("|---|").append("---|".repeat(m.size())).append('\n');
        linha(sb, "N de mercados na base", m, x -> Integer.toString(x.nMercados()));
        linha(sb, "mercados com cesta completa", m, x -> Integer.toString(x.cestaCompleta()));
        linha(sb, "completude média", m, x -> virgula(num(x.completudeMedia(), 3)));
        linha(sb, "mercados acima do piso de " + virgula(num(config.completudeMinima(), 2)),
                m, x -> Integer.toString(x.acimaDoPiso()));
        linha(sb, "correlação de ordem com o braço SKU (Kendall τ-b)", m,
                x -> virgula(num(x.tau(), 3)));
        linha(sb, "dos 6 primeiros, quantos saem do top-6", m, x -> Integer.toString(x.top6Saem()));
        linha(sb, "dos 6 primeiros, quantos trocam de posição", m,
                x -> Integer.toString(x.top6TrocamPosicao()));
        return sb.toString();
    }

    private static void linha(StringBuilder sb, String rotulo, List<Medida> m,
                              java.util.function.Function<Medida, String> valor) {
        sb.append("| ").append(rotulo).append(" | ")
                .append(String.join(" | ", m.stream().map(valor).toList())).append(" |\n");
    }

    /** Locale fixo: sem isso a saida muda de ponto para virgula conforme a maquina. */
    private static String num(double valor, int casas) {
        return String.format(Locale.ROOT, "%." + casas + "f", valor);
    }

    private static String virgula(String numero) {
        return numero.replace('.', ',');
    }
}
