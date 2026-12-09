package br.mercador.experiment;

import br.mercador.basket.application.ItemSolicitado;
import br.mercador.basket.application.ResolvedorDeItens;
import br.mercador.recommendation.RecomendacaoProperties;
import br.mercador.recommendation.application.MontadorDeCandidatosService;
import br.mercador.recommendation.application.PedidoDeRecomendacao;
import br.mercador.recommendation.domain.CandidatoMercado;
import br.mercador.recommendation.domain.ElicitacaoDeReferencia;
import br.mercador.recommendation.domain.RegraDeImputacao;
import br.mercador.shared.csv.Csv;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A montagem dos tres bracos de substituicao sobre a base carregada: le o
 * arquivo de bracos, confronta com o catalogo, confere que o banco tem uma
 * coleta so e monta os candidatos de cada braco.
 *
 * <p>Saiu de {@link ExperimentoClasseVsSku} para ser usada tambem por
 * {@link ExperimentoDeSensibilidade}: os dois experimentos tem de medir
 * EXATAMENTE os mesmos bracos, e duas copias deste codigo seriam livres para
 * divergir. O codigo e o mesmo que estava la; so mudou de casa, e a montagem
 * dos candidatos ganhou a regra de imputacao como parametro.
 */
final class MontagemDosBracos {

    private static final Logger log = LoggerFactory.getLogger(MontagemDosBracos.class);

    /** Ordem de exibicao, e tambem o braco de referencia: o primeiro. */
    static final List<String> ORDEM = List.of("sku", "classe2", "cheia");

    private final MontadorDeCandidatosService montador;
    private final ResolvedorDeItens resolvedor;
    private final RecomendacaoProperties config;
    private final JdbcTemplate jdbc;
    private final boolean aceitarBaseMista;
    private final double latitude;
    private final double longitude;
    private final double raioKm;
    private final String arquivoBracos;

    MontagemDosBracos(MontadorDeCandidatosService montador, ResolvedorDeItens resolvedor,
                      RecomendacaoProperties config, JdbcTemplate jdbc,
                      boolean aceitarBaseMista, double latitude, double longitude,
                      double raioKm, String arquivoBracos) {
        this.montador = montador;
        this.resolvedor = resolvedor;
        this.config = config;
        this.jdbc = jdbc;
        this.aceitarBaseMista = aceitarBaseMista;
        this.latitude = latitude;
        this.longitude = longitude;
        this.raioKm = raioKm;
        this.arquivoBracos = arquivoBracos;
    }

    /** Uma coleta presente no banco. */
    record Fonte(String nome, long observacoes, long mercados, long gtins) {
    }

    /**
     * Recusa rodar sobre banco com mais de uma coleta.
     *
     * <p>Esta checagem existe por causa de um erro que aconteceu de verdade: o
     * banco de desenvolvimento tinha a base de 22/09 E o censo de 30/09
     * carregados juntos, e nada no caminho avisava. {@code preco_vigente} e
     * {@code DISTINCT ON (gtin, cnpj)} ordenado por data — ele nao sabe de
     * fonte, entao as duas coletas se misturam: a mais nova ganha onde as duas
     * tem o par, e a mais velha PREENCHE as lacunas. O efeito e silencioso e
     * grande: 102 mercados viram 114, as medianas de imputacao mudam, e o
     * experimento mede uma populacao diferente da que o texto declara.
     *
     * <p>Numero errado na monografia sem nenhum sintoma e exatamente o que esta
     * classe nao pode produzir. Entao ela para, nomeia as coletas que achou e
     * diz como consertar. {@code --mercador.experimento.aceitar-base-mista=true}
     * segue em frente, para quem QUISER medir a uniao — e nesse caso as coletas
     * vao para {@code populacao.csv} e para o cabecalho da tabela, para o
     * artefato dizer sobre o que ele fala.
     */
    List<Fonte> exigirPopulacaoDeclarada() {
        List<Fonte> fontes = new ArrayList<>();
        jdbc.query("""
                SELECT fonte,
                       count(*)             AS observacoes,
                       count(DISTINCT cnpj) AS mercados,
                       count(DISTINCT gtin) AS gtins
                FROM observacao_preco
                GROUP BY fonte
                ORDER BY fonte
                """, rs -> {
            fontes.add(new Fonte(rs.getString("fonte"), rs.getLong("observacoes"),
                    rs.getLong("mercados"), rs.getLong("gtins")));
        });

        if (fontes.isEmpty()) {
            throw new IllegalStateException("Nao ha observacao nenhuma no banco. "
                    + "Carregue a base antes: mvn spring-boot:run "
                    + "-Dspring-boot.run.profiles=carga,carga-censo (30/09) "
                    + "ou carga,carga-censo-nov (10/11)");
        }
        for (Fonte f : fontes) {
            log.info("Coleta no banco: '{}' com {} observacoes, {} mercados, {} GTINs.",
                    f.nome(), f.observacoes(), f.mercados(), f.gtins());
        }
        if (fontes.size() > 1 && !aceitarBaseMista) {
            StringBuilder quais = new StringBuilder();
            for (Fonte f : fontes) {
                quais.append(System.lineSeparator())
                        .append("  - ").append(f.nome()).append(": ")
                        .append(f.observacoes()).append(" observacoes, ")
                        .append(f.mercados()).append(" mercados");
            }
            throw new IllegalStateException(("O experimento foi recusado: o banco tem %d "
                    + "coletas carregadas, e os tres bracos seriam medidos sobre a UNIAO "
                    + "delas, nao sobre a base que a ADR-013 9 declara.%s%n%n"
                    + "Para medir um censo so, recrie o banco com ele sozinho:%n"
                    + "  docker compose down -v && docker compose up -d%n"
                    + "  mvn spring-boot:run -Dspring-boot.run.profiles=carga,carga-censo%n"
                    + "  (ou carga,carga-censo-nov para o censo de 10/11)%n%n"
                    + "Nada se perde: as bases sao CSVs em src/main/resources/seed.%n"
                    + "Para medir a uniao de proposito, passe "
                    + "--mercador.experimento.aceitar-base-mista=true.")
                    .formatted(fontes.size(), quais));
        }
        return fontes;
    }

    /** O arquivo de bracos, ja confrontado com o catalogo carregado. */
    Map<String, Map<String, Set<Long>>> lerBracosAjustados() throws IOException {
        return ajustarAoCatalogo(lerBracos());
    }

    /**
     * Os candidatos de cada braco, na ordem de {@link #ORDEM}, com a regra de
     * imputacao informada ({@link RegraDeImputacao#MEDIANA} na producao).
     */
    Map<String, List<CandidatoMercado>> candidatos(Map<String, Map<String, Set<Long>>> bracos,
                                                   RegraDeImputacao regra) {
        var pesos = ElicitacaoDeReferencia.pesos();
        Map<String, List<CandidatoMercado>> candidatos = new LinkedHashMap<>();
        for (String braco : ORDEM) {
            List<ItemSolicitado> solicitados = new ArrayList<>();
            for (var e : bracos.get(braco).entrySet()) {
                // Quantidade 1 por classe: o experimento mede a substituicao de
                // marca, nao o peso de cada item na cesta.
                solicitados.add(ehGtin(e.getKey())
                        ? ItemSolicitado.porGtin(Long.parseLong(e.getKey()), 1)
                        : ItemSolicitado.porClasse(e.getKey(), e.getValue(), 1));
            }
            var resolvida = resolvedor.resolver(solicitados);
            var pedido = new PedidoDeRecomendacao(resolvida.itens(), latitude, longitude,
                    raioKm, config.municipioIbgePadrao(), pesos, resolvida.rotulos());

            List<CandidatoMercado> doBraco = montador.montar(pedido, regra);
            candidatos.put(braco, doBraco);

            if (doBraco.size() >= config.maxCandidatos()) {
                log.warn("O braco '{}' encostou no teto de max-candidatos ({}): "
                                + "o resultado e um RECORTE dos mercados mais proximos, "
                                + "nao a regiao. Suba --mercador.recomendacao.max-candidatos.",
                        braco, config.maxCandidatos());
            }
            log.info("Braco '{}' (imputacao {}): {} mercados, {} itens na cesta, "
                            + "{} GTINs aceitos.",
                    braco, regra, doBraco.size(), resolvida.itens().size(),
                    resolvida.itens().stream()
                            .mapToInt(i -> i.chave().gtinsAceitos().size()).sum());
        }
        return candidatos;
    }

    static boolean ehGtin(String chave) {
        return chave.chars().allMatch(Character::isDigit);
    }

    /**
     * Confronta o conjunto aceito declarado com o catalogo carregado.
     *
     * <p>Duas situacoes, tratadas de forma oposta de proposito:
     * <ul>
     *   <li>GTIN declarado que <b>nao tem produto</b> na base (nenhuma
     *   observacao): sai do braco, com aviso. Aceitar uma marca sem preco em
     *   lugar nenhum nao muda nenhum ranking, e o resolvedor a recusaria como
     *   "fora da classe" — o arquivo de bracos lista o catalogo inteiro, e nem
     *   todo membro do catalogo aparece em toda coleta.</li>
     *   <li>GTIN declarado que <b>tem produto mas nao pertence a classe</b>: o
     *   experimento PARA. Isso e o arquivo de bracos discordando da curadoria
     *   de {@code produto-classe.csv}, e medir mesmo assim mudaria a politica
     *   declarada sem ninguem saber.</li>
     * </ul>
     */
    private Map<String, Map<String, Set<Long>>> ajustarAoCatalogo(
            Map<String, Map<String, Set<Long>>> bracos) {
        Map<Long, String> classeDoGtin = new java.util.HashMap<>();
        jdbc.query("""
                SELECT p.gtin, c.slug
                FROM produto p
                LEFT JOIN classe_produto c ON c.id = p.classe_id
                """, rs -> {
            classeDoGtin.put(rs.getLong("gtin"), rs.getString("slug"));
        });

        List<String> divergentes = new ArrayList<>();
        for (var braco : bracos.entrySet()) {
            for (var item : braco.getValue().entrySet()) {
                if (ehGtin(item.getKey())) {
                    continue;
                }
                var mantidos = new LinkedHashSet<Long>();
                for (Long gtin : item.getValue()) {
                    if (!classeDoGtin.containsKey(gtin)) {
                        log.info("Braco '{}', classe '{}': GTIN {} sem observacao nesta base, "
                                + "fica fora do conjunto aceito.", braco.getKey(), item.getKey(), gtin);
                    } else if (!item.getKey().equals(classeDoGtin.get(gtin))) {
                        // Duas situacoes diferentes, e o diagnostico muda com ela:
                        // o GTIN pode estar NOUTRA classe (erro de arquivo de
                        // bracos) ou em CLASSE NENHUMA (foi excluido do
                        // catalogo, e o arquivo de bracos ficou para tras). A
                        // segunda dizia "esta em 'null'", que nao e informacao.
                        String onde = classeDoGtin.get(gtin);
                        divergentes.add(onde == null
                                ? "%s: %d declarado em '%s', mas esta SEM CLASSE no catalogo "
                                        .formatted(braco.getKey(), gtin, item.getKey())
                                        + "(excluido em produto-classe.csv) e tem observacao "
                                        + "nesta base - atualize o arquivo de bracos"
                                : "%s: %d declarado em '%s', no catalogo esta em '%s'"
                                        .formatted(braco.getKey(), gtin, item.getKey(), onde));
                    } else {
                        mantidos.add(gtin);
                    }
                }
                if (mantidos.isEmpty()) {
                    throw new IllegalStateException("braco '%s', classe '%s': nenhum GTIN "
                            .formatted(braco.getKey(), item.getKey())
                            + "aceito tem observacao nesta base");
                }
                item.setValue(mantidos);
            }
        }
        if (!divergentes.isEmpty()) {
            throw new IllegalStateException(("O experimento foi recusado: %s discorda de "
                    + "produto-classe.csv em %d GTIN(s).%n%s")
                    .formatted(arquivoBracos, divergentes.size(),
                            String.join(System.lineSeparator(), divergentes)));
        }
        return bracos;
    }

    /** braco -> (chave do item -> conjunto aceito). TreeMap para ordem estavel. */
    private Map<String, Map<String, Set<Long>>> lerBracos() throws IOException {
        Map<String, Map<String, Set<Long>>> bracos = new LinkedHashMap<>();
        for (String braco : ORDEM) {
            bracos.put(braco, new TreeMap<>());
        }
        try (BufferedReader leitor = new BufferedReader(new InputStreamReader(
                new ClassPathResource(arquivoBracos).getInputStream(), StandardCharsets.UTF_8))) {
            leitor.readLine();
            String linha;
            while ((linha = leitor.readLine()) != null) {
                if (linha.isBlank()) {
                    continue;
                }
                List<String> c = Csv.dividir(linha);
                Map<String, Set<Long>> doBraco = bracos.get(c.get(0).trim());
                if (doBraco == null) {
                    throw new IllegalArgumentException("braco desconhecido: " + c.get(0));
                }
                // No braco SKU o item e o proprio GTIN, nao a classe: e isso que
                // faz o braco de referencia rodar em modo SKU de verdade, e nao
                // numa classe de um elemento que apenas se parece com ele.
                String chave = "sku".equals(c.get(0).trim()) ? c.get(2).trim() : c.get(1).trim();
                doBraco.computeIfAbsent(chave, k -> new LinkedHashSet<>())
                        .add(Long.parseLong(c.get(2).trim()));
            }
        }
        for (var e : bracos.entrySet()) {
            if (e.getValue().isEmpty()) {
                throw new IllegalStateException("braco sem itens: " + e.getKey());
            }
        }
        return bracos;
    }
}
