package br.mercador.pricing.persistence;

import br.mercador.basket.domain.ChaveDeItem;
import br.mercador.basket.domain.ItemDaLista;
import br.mercador.recommendation.domain.OfertaLocal;
import br.mercador.recommendation.domain.RegraDeImputacao;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Leitura dos precos que alimentam a recomendacao.
 *
 * <p>Le das views materializadas, nao do log bruto: {@code preco_vigente} ja
 * resolveu "qual a ultima observacao de cada produto em cada mercado", que e
 * uma consulta cara para rodar a cada requisicao de usuario.
 *
 * <h2>Aqui mora a unica ramificacao por modo</h2>
 *
 * <p>SKU e classe diferem em QUEM preenche o mapa de precos, e nada mais
 * (ADR-013 4). Este leitor e esse "quem": ele resolve o conjunto aceito de cada
 * item na marca mais barata disponivel em cada mercado, e entrega ao montador
 * uma {@link OfertaLocal} por item. O montador nao sabe qual dos dois chegou.
 */
@Repository
public class PrecoVigenteReader {

    private final NamedParameterJdbcTemplate jdbc;

    public PrecoVigenteReader(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Precos vigentes por GTIN, indexados por CNPJ. Forma antiga, preservada
     * para quem consulta por GTIN cru.
     *
     * <p>Observacoes mais velhas que {@code idadeMaximaHoras} sao ignoradas. Um
     * preco de duas semanas atras nao e informacao, e ruido com aparencia de
     * informacao - melhor tratar como ausente e deixar a imputacao agir.
     */
    public Map<String, Map<Long, BigDecimal>> porMercado(List<Long> gtins,
                                                         List<String> cnpjs,
                                                         double idadeMaximaHoras) {
        if (gtins.isEmpty() || cnpjs.isEmpty()) {
            return Map.of();
        }
        Map<String, Map<Long, BigDecimal>> porMercado = new HashMap<>();
        jdbc.query("""
                SELECT pv.gtin, pv.cnpj, pv.valor
                FROM preco_vigente pv
                WHERE pv.gtin IN (:gtins)
                  AND pv.cnpj IN (:cnpjs)
                  AND pv.idade_horas <= :idadeMaxima
                """,
                new MapSqlParameterSource()
                        .addValue("gtins", gtins)
                        .addValue("cnpjs", cnpjs)
                        .addValue("idadeMaxima", idadeMaximaHoras),
                rs -> {
                    porMercado.computeIfAbsent(rs.getString("cnpj").trim(), c -> new HashMap<>())
                            .put(rs.getLong("gtin"), rs.getBigDecimal("valor"));
                });
        return porMercado;
    }

    /**
     * A marca aceita mais barata de cada item, em cada mercado.
     *
     * <p>Num mercado, o item esta atendido se QUALQUER GTIN do conjunto aceito
     * tem preco vigente ali, e vale o MENOR deles (ADR-013 2).
     *
     * <p><b>Uma consulta, independente do tamanho da lista.</b> O filtro de
     * idade roda no SQL e a disputa entre marcas acontece depois dele, em
     * memoria — nunca o contrario. Materializar o preco da classe inverteria a
     * ordem: uma marca barata e velha ganharia a disputa e so depois seria
     * descartada pelo filtro, levando consigo uma alternativa fresca que
     * atenderia o mercado (ADR-013 3.1).
     *
     * <p>A disputa fica em Java, e nao no {@code DISTINCT ON} que a 3.1
     * esboca, por um motivo que o esboco nao cobre: o mapa GTIN -> item nao e
     * uma funcao. Uma mesma requisicao pode pedir o GTIN X como SKU e uma
     * classe cujo conjunto aceito contem X, e aí o mesmo preco pertence a dois
     * itens. Resolver por item, sobre o resultado de uma consulta so, trata
     * esse caso e mantem a propriedade de nao crescer em numero de consultas.
     *
     * <p>Desempate deterministico: menor valor, depois observacao mais recente,
     * depois menor GTIN. Sem a ultima regra, dois GTINs com preco e data iguais
     * poderiam alternar entre execucoes e o experimento deixaria de ser
     * reproduzivel.
     */
    public Map<String, Map<String, OfertaLocal>> ofertasPorMercado(
            List<ItemDaLista> itens, List<String> cnpjs, double idadeMaximaHoras) {

        Set<Long> todos = gtinsDe(itens);
        if (todos.isEmpty() || cnpjs.isEmpty()) {
            return Map.of();
        }

        // cnpj -> gtin -> (valor, data, marca)
        Map<String, Map<Long, Cotacao>> cotacoes = new HashMap<>();
        jdbc.query("""
                SELECT pv.gtin, pv.cnpj, pv.valor, pv.data_venda, p.marca
                FROM preco_vigente pv
                JOIN produto p ON p.gtin = pv.gtin
                WHERE pv.gtin IN (:gtins)
                  AND pv.cnpj IN (:cnpjs)
                  AND pv.idade_horas <= :idadeMaxima
                """,
                new MapSqlParameterSource()
                        .addValue("gtins", todos)
                        .addValue("cnpjs", cnpjs)
                        .addValue("idadeMaxima", idadeMaximaHoras),
                rs -> {
                    cotacoes.computeIfAbsent(rs.getString("cnpj").trim(), c -> new HashMap<>())
                            .put(rs.getLong("gtin"), new Cotacao(
                                    rs.getLong("gtin"),
                                    rs.getBigDecimal("valor"),
                                    rs.getTimestamp("data_venda").toInstant(),
                                    rs.getString("marca")));
                });

        Map<String, Map<String, OfertaLocal>> porMercado = new HashMap<>();
        for (var entrada : cotacoes.entrySet()) {
            Map<Long, Cotacao> doMercado = entrada.getValue();
            Map<String, OfertaLocal> ofertas = new HashMap<>();
            for (ItemDaLista item : itens) {
                item.chave().gtinsAceitos().stream()
                        .map(doMercado::get)
                        .filter(c -> c != null)
                        .min(DESEMPATE)
                        .ifPresent(c -> ofertas.put(item.id(),
                                new OfertaLocal(c.gtin(), c.marca(), c.valor())));
            }
            if (!ofertas.isEmpty()) {
                porMercado.put(entrada.getKey(), Map.copyOf(ofertas));
            }
        }
        return Map.copyOf(porMercado);
    }

    private static final Comparator<Cotacao> DESEMPATE = Comparator
            .comparing(Cotacao::valor)
            .thenComparing(Cotacao::dataVenda, Comparator.reverseOrder())
            .thenComparingLong(Cotacao::gtin);

    private record Cotacao(long gtin, BigDecimal valor, Instant dataVenda, String marca) {
    }

    /**
     * Preco mediano por ITEM - base da imputacao de faltantes (ADR-007).
     *
     * <p>Um item sem mediana nao aparece no mapa. Isso e proposital: significa
     * que ele nao tem preco em lugar nenhum da base, e o montador precisa saber
     * disso para tira-lo da conta em vez de imputar um zero.
     *
     * <p><b>Os dois modos usam fontes diferentes, e de proposito.</b> Chave
     * {@code Sku} le {@code preco_mediano_regional}, a view materializada que
     * ja existia. Chave {@code Classe} calcula em tempo de consulta, porque uma
     * mediana por classe NAO pode ser materializada: ela depende do conjunto
     * aceito, que e por requisicao, e uma mediana dos 4 membros nao vale para
     * quem aceita 2 (ADR-013 3.2).
     *
     * <p>No calculo por classe, o menor preco de cada mercado entra ANTES da
     * mediana. Nao e detalhe: a alternativa ingenua — mediana de todas as
     * observacoes da classe — inclui os precos das marcas caras que o
     * consumidor nao compraria, sobe a mediana e portanto ENCARECE o item
     * imputado, penalizando mercados incompletos alem do devido e contaminando
     * justamente o criterio que a ADR-013 existe para consertar. A pergunta que
     * a imputacao responde e "quanto eu gastaria comprando isto em outro
     * lugar", e em outro lugar o consumidor tambem compra a marca mais barata
     * disponivel.
     *
     * <p>Com um GTIN so no conjunto aceito, o calculo por classe degenera
     * exatamente no valor da view — ha teste que afirma isso.
     */
    public Map<String, BigDecimal> medianasPorItem(List<ItemDaLista> itens) {
        if (itens.isEmpty()) {
            return Map.of();
        }
        Map<String, BigDecimal> medianas = new HashMap<>();

        List<Long> gtinsDeSku = itens.stream()
                .map(ItemDaLista::chave)
                .filter(c -> c instanceof ChaveDeItem.Sku)
                .map(c -> ((ChaveDeItem.Sku) c).gtin())
                .distinct()
                .toList();
        if (!gtinsDeSku.isEmpty()) {
            Map<Long, BigDecimal> daView = medianasRegionais(gtinsDeSku);
            for (ItemDaLista item : itens) {
                if (item.chave() instanceof ChaveDeItem.Sku sku) {
                    BigDecimal m = daView.get(sku.gtin());
                    if (m != null) {
                        medianas.put(item.id(), m);
                    }
                }
            }
        }

        List<ItemDaLista> deClasse = itens.stream()
                .filter(i -> i.chave() instanceof ChaveDeItem.Classe)
                .toList();
        if (!deClasse.isEmpty()) {
            medianas.putAll(medianasEmTempoDeConsulta(deClasse));
        }
        return Map.copyOf(medianas);
    }

    /** Preco mediano regional por GTIN, da view materializada. */
    public Map<Long, BigDecimal> medianasRegionais(List<Long> gtins) {
        if (gtins.isEmpty()) {
            return Map.of();
        }
        Map<Long, BigDecimal> medianas = new HashMap<>();
        jdbc.query("""
                SELECT m.gtin, m.mediana
                FROM preco_mediano_regional m
                WHERE m.gtin IN (:gtins)
                """,
                new MapSqlParameterSource("gtins", gtins),
                rs -> {
                    medianas.put(rs.getLong("gtin"), rs.getBigDecimal("mediana"));
                });
        return Map.copyOf(medianas);
    }

    /**
     * Uma consulta para todas as classes da lista; a mediana sai em memoria.
     *
     * <p>Sem filtro de CNPJ nem de idade, igual a {@code preco_mediano_regional}:
     * a imputacao responde "quanto custa isto na regiao", nao "nos mercados
     * desta consulta". Restringir aos candidatos faria a mediana mudar conforme
     * o raio pedido.
     */
    private Map<String, BigDecimal> medianasEmTempoDeConsulta(List<ItemDaLista> itens) {
        return referenciasEmTempoDeConsulta(itens, PrecoVigenteReader::mediana);
    }

    /**
     * O valor de referencia de cada item sob outra regra de imputacao — so para
     * a analise de sensibilidade ({@code ExperimentoDeSensibilidade}).
     *
     * <p>{@link RegraDeImputacao#MEDIANA} devolve exatamente
     * {@link #medianasPorItem}, pelo mesmo caminho da producao. As outras
     * regras sao calculadas em tempo de consulta para TODOS os itens, SKU
     * inclusive: com um GTIN so, o conjunto "menor preco de cada mercado" e o
     * proprio preco de cada mercado, que e a mesma populacao da view.
     *
     * <p>Um item sem preco em lugar nenhum continua fora do mapa, em qualquer
     * regra — inclusive em {@link RegraDeImputacao#ZERO}: "sem referencia" e
     * "custa zero" sao coisas diferentes para a completude.
     */
    public Map<String, BigDecimal> referenciasPorItem(List<ItemDaLista> itens,
                                                      RegraDeImputacao regra) {
        Objects.requireNonNull(regra, "regra");
        if (regra == RegraDeImputacao.MEDIANA) {
            return medianasPorItem(itens);
        }
        if (itens.isEmpty()) {
            return Map.of();
        }
        return Map.copyOf(referenciasEmTempoDeConsulta(itens, regra::referencia));
    }

    private Map<String, BigDecimal> referenciasEmTempoDeConsulta(
            List<ItemDaLista> itens, Function<List<BigDecimal>, BigDecimal> regra) {
        Set<Long> todos = gtinsDe(itens);

        // gtin -> cnpj -> valor
        Map<Long, Map<String, BigDecimal>> porGtin = new HashMap<>();
        jdbc.query("""
                SELECT pv.gtin, pv.cnpj, pv.valor
                FROM preco_vigente pv
                WHERE pv.gtin IN (:gtins)
                """,
                new MapSqlParameterSource("gtins", todos),
                rs -> {
                    porGtin.computeIfAbsent(rs.getLong("gtin"), g -> new HashMap<>())
                            .put(rs.getString("cnpj").trim(), rs.getBigDecimal("valor"));
                });

        Map<String, BigDecimal> referencias = new HashMap<>();
        for (ItemDaLista item : itens) {
            // O MENOR preco de cada mercado, entre as marcas aceitas.
            Map<String, BigDecimal> maisBaratoPorMercado = new TreeMap<>();
            for (Long gtin : item.chave().gtinsAceitos()) {
                for (var e : porGtin.getOrDefault(gtin, Map.of()).entrySet()) {
                    maisBaratoPorMercado.merge(e.getKey(), e.getValue(),
                            (a, b) -> a.compareTo(b) <= 0 ? a : b);
                }
            }
            if (!maisBaratoPorMercado.isEmpty()) {
                referencias.put(item.id(),
                        regra.apply(new ArrayList<>(maisBaratoPorMercado.values())));
            }
        }
        return referencias;
    }

    /**
     * Mediana com interpolacao linear, igual ao {@code PERCENTILE_CONT(0.5)} do
     * Postgres: em amostra par, a media dos dois centrais.
     *
     * <p>{@code PERCENTILE_DISC} devolveria um dos valores observados, e a
     * mediana por classe passaria a saltar entre precos reais conforme o
     * conjunto aceito muda de paridade. A view materializada usa
     * {@code PERCENTILE_CONT}, e os dois caminhos precisam dar o mesmo numero.
     */
    static BigDecimal mediana(List<BigDecimal> valores) {
        List<BigDecimal> ordenados = new ArrayList<>(valores);
        ordenados.sort(Comparator.naturalOrder());
        int n = ordenados.size();
        if (n % 2 == 1) {
            return ordenados.get(n / 2);
        }
        return ordenados.get(n / 2 - 1)
                .add(ordenados.get(n / 2))
                .divide(BigDecimal.valueOf(2), 10, RoundingMode.HALF_UP)
                .stripTrailingZeros();
    }

    private static Set<Long> gtinsDe(List<ItemDaLista> itens) {
        Set<Long> todos = new HashSet<>();
        for (ItemDaLista item : itens) {
            todos.addAll(item.chave().gtinsAceitos());
        }
        return todos;
    }
}
