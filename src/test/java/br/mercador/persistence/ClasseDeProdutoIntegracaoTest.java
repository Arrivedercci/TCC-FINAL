package br.mercador.persistence;

import br.mercador.basket.application.ItemSolicitado;
import br.mercador.basket.application.ResolvedorDeItens;
import br.mercador.basket.domain.ItemDaLista;
import br.mercador.ingestion.persistence.ClasseDeProdutoRepository;
import br.mercador.ingestion.persistence.IngestaoRepository;
import br.mercador.ingestion.seed.CargaDaBaseReal;
import br.mercador.ingestion.seed.CargaDeClasses;
import br.mercador.pricing.persistence.PrecoVigenteReader;
import br.mercador.pricing.persistence.ProjecoesService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A carga de classes contra PostGIS real, com os CSVs de verdade.
 *
 * <p>O que so da para afirmar aqui: que a migracao V2 aplica, que o invariante
 * de substituibilidade da ADR-013 2.3 esta satisfeito pelos arquivos como eles
 * estao hoje, e que a mediana por classe muda quando o conjunto aceito muda.
 *
 * <p>Os metodos sao ORDENADOS: a carga do censo acontece uma vez e os testes
 * seguintes leem o banco que ela deixou. Recarregar 746 observacoes por teste
 * custaria minutos sem provar nada de novo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Classe de produto contra PostGIS real")
class ClasseDeProdutoIntegracaoTest {

    private static final DockerImageName IMAGEM = DockerImageName
            .parse("postgis/postgis:16-3.4")
            .asCompatibleSubstituteFor("postgres");

    @Container
    @SuppressWarnings("resource")
    static final PostgreSQLContainer<?> POSTGIS = new PostgreSQLContainer<>(IMAGEM)
            .withDatabaseName("mercador")
            .withUsername("mercador")
            .withPassword("mercador");

    @DynamicPropertySource
    static void apontarParaOContainer(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", POSTGIS::getJdbcUrl);
        registro.add("spring.datasource.username", POSTGIS::getUsername);
        registro.add("spring.datasource.password", POSTGIS::getPassword);
    }

    private static final String CENSO = "seed/observacoes-censo-30set.csv";
    private static final String FONTE = "censo-manual-gtin-30set";
    private static final String ACUCAR = "acucar-cristal-1kg";
    private static final long CAETE = 7897261800011L;
    private static final long ARCO_VERDE = 7890232726754L;

    @Autowired private IngestaoRepository ingestao;
    @Autowired private ProjecoesService projecoes;
    @Autowired private CargaDeClasses classes;
    @Autowired private ClasseDeProdutoRepository repositorio;
    @Autowired private PrecoVigenteReader precos;
    @Autowired private ResolvedorDeItens resolvedor;
    @Autowired private JdbcTemplate jdbc;

    /**
     * Instancia direta porque {@link CargaDaBaseReal} e {@code @Profile("carga")}:
     * ativar o profile faria o runner rodar na subida do contexto, com o arquivo
     * padrao, antes de o teste poder escolher qual base carregar.
     */
    private void carregarOCenso() throws IOException {
        new CargaDaBaseReal(ingestao, projecoes, classes, CENSO, FONTE).run();
    }

    @Test
    @Order(1)
    @DisplayName("a carga do censo passa e a view classe_inconsistente fica vazia")
    void cargaPassaEInvarianteVale() throws IOException {
        carregarOCenso();

        // 8 da cesta de 30/09 + farinha de trigo e coxa, do censo de 10/11:
        // classes.csv e um catalogo so, carregado com qualquer base.
        assertThat(contar("SELECT count(*) FROM classe_produto")).isEqualTo(10);
        assertThat(contar("SELECT count(*) FROM observacao_preco")).isEqualTo(746);

        // O coracao do teste: se a view listasse algo, a carga acima teria
        // falhado. Afirmar a lista vazia deixa o motivo explicito.
        assertThat(repositorio.inconsistencias()).isEmpty();

        // Todo produto classificado tem a apresentacao da propria classe.
        assertThat(contar("""
                SELECT count(*) FROM produto p
                JOIN classe_produto c ON c.id = p.classe_id
                WHERE p.unidade_medida = c.unidade_medida
                  AND p.quantidade_embalagem = c.quantidade_embalagem
                """)).isEqualTo(contar("SELECT count(*) FROM produto WHERE classe_id IS NOT NULL"));

        // E a marca, que a tela precisa para dizer qual foi contada.
        assertThat(contar("SELECT count(*) FROM produto WHERE classe_id IS NOT NULL AND marca IS NULL"))
                .isZero();
    }

    @Test
    @Order(2)
    @DisplayName("a carga com classes continua idempotente")
    void idempotente() throws IOException {
        long classesAntes = contar("SELECT count(*) FROM classe_produto");
        long produtosAntes = contar("SELECT count(*) FROM produto WHERE classe_id IS NOT NULL");
        long obsAntes = contar("SELECT count(*) FROM observacao_preco");

        carregarOCenso();

        assertThat(contar("SELECT count(*) FROM classe_produto")).isEqualTo(classesAntes);
        assertThat(contar("SELECT count(*) FROM produto WHERE classe_id IS NOT NULL"))
                .isEqualTo(produtosAntes);
        assertThat(contar("SELECT count(*) FROM observacao_preco")).isEqualTo(obsAntes);
        assertThat(repositorio.inconsistencias()).isEmpty();
    }

    @Test
    @Order(3)
    @DisplayName("GTIN de outra apresentacao na classe aparece na view e derruba a carga")
    void classeInconsistenteRecusaACarga() {
        // Um GTIN de 500 g na classe de 1 kg e exatamente o erro que a 2.3
        // existe para barrar. Simulamos por fora, como quem carregou dados na
        // mao — que e o caso que o ADR-013 10 declara como risco residual.
        jdbc.update("""
                UPDATE produto SET classe_id = (SELECT id FROM classe_produto WHERE slug = ?),
                                   unidade_medida = 'KG', quantidade_embalagem = 0.500
                WHERE gtin = ?
                """, ACUCAR, ARCO_VERDE);
        try {
            assertThat(repositorio.inconsistencias())
                    .anyMatch(v -> v.contains(Long.toString(ARCO_VERDE)) && v.contains(ACUCAR));

            // Catalogo com mapeamento VAZIO: assim o UPDATE nao reescreve a
            // linha adulterada e a recusa e o que se observa.
            var semMapeamento = new CargaDeClasses.Catalogo(List.of(), List.of(), 0, 0);
            assertThatThrownBy(() -> classes.aplicarMapeamento(semMapeamento))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("recusada")
                    .hasMessageContaining(Long.toString(ARCO_VERDE));
        } finally {
            // Devolve a apresentacao correta: os testes seguintes leem este banco.
            jdbc.update("""
                    UPDATE produto SET unidade_medida = 'KG', quantidade_embalagem = 1.000
                    WHERE gtin = ?
                    """, ARCO_VERDE);
        }
        assertThat(repositorio.inconsistencias()).isEmpty();
    }

    @Test
    @Order(4)
    @DisplayName("restringir a classe a duas marcas muda a mediana de imputacao")
    void medianaDependeDoConjuntoAceito() {
        BigDecimal cheia = mediana(ItemSolicitado.porClasse(ACUCAR, 1));
        BigDecimal duasMarcas = mediana(ItemSolicitado.porClasse(
                ACUCAR, java.util.Set.of(CAETE, ARCO_VERDE), 1));

        // A diferenca e o ponto da ADR-013 3.2: uma mediana materializada sobre
        // os 6 membros nao vale para quem aceita 2.
        assertThat(cheia).isNotEqualByComparingTo(duasMarcas);

        // Valores da medicao independente sobre o censo de 30/09. Se o Java
        // divergir daqui, um dos dois esta errado e e isso que se quer saber.
        assertThat(cheia).isEqualByComparingTo(new BigDecimal("3.790"));
        assertThat(duasMarcas).isEqualByComparingTo(new BigDecimal("3.990"));
    }

    @Test
    @Order(5)
    @DisplayName("a mediana da classe usa o MENOR preco por mercado, nao todas as observacoes")
    void medianaUsaOMenorPorMercado() {
        BigDecimal cheia = mediana(ItemSolicitado.porClasse(ACUCAR, 1));

        // A unidade de observacao e o MERCADO, nao o par (mercado, marca). Esta
        // consulta reproduz a regra em SQL; se o leitor tivesse tomado todas as
        // observacoes, os dois numeros nao bateriam.
        BigDecimal porMercado = jdbc.queryForObject("""
                WITH menor_por_mercado AS (
                    SELECT pv.cnpj, MIN(pv.valor) AS menor
                    FROM preco_vigente pv
                    JOIN produto p ON p.gtin = pv.gtin
                    JOIN classe_produto c ON c.id = p.classe_id
                    WHERE c.slug = ?
                    GROUP BY pv.cnpj
                )
                SELECT PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY menor)
                FROM menor_por_mercado
                """, BigDecimal.class, ACUCAR);
        assertThat(cheia).isEqualByComparingTo(porMercado);

        // E ela NAO e a mediana ingenua de todas as observacoes da classe.
        BigDecimal ingenua = jdbc.queryForObject("""
                SELECT PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY pv.valor)
                FROM preco_vigente pv
                JOIN produto p ON p.gtin = pv.gtin
                JOIN classe_produto c ON c.id = p.classe_id
                WHERE c.slug = ?
                """, BigDecimal.class, ACUCAR);
        assertThat(cheia).isNotEqualByComparingTo(ingenua);

        // ATENCAO ao sentido da diferenca. A ADR-013 3.2 afirmava que a
        // ingenua "sobe a mediana e portanto encarece o item imputado". No
        // censo de 30/09 isso e FALSO: aqui a ingenua e MENOR (3,62 contra
        // 3,79), e em 8 classes ela sobe em 1, empata em 4 e desce em 3. O
        // motivo e que a ingenua pondera cada mercado pelo numero de marcas que
        // ele estoca, e quem estoca seis marcas de acucar e o atacarejo barato.
        // O defeito da ingenua nao e o sinal do vies: e ser uma media sobre a
        // populacao errada, e por isso a DIRECAO nao e afirmada aqui: ela e
        // propriedade desta base, nao do metodo, e travar o sinal faria este
        // teste falhar quando a coleta crescer, por um motivo que nao e defeito.

        // Ha mercados com mais de uma marca aceita: sem isso as duas medianas
        // seriam iguais por construcao e este teste nao provaria nada.
        long observacoes = jdbc.queryForObject(SQL_OBSERVACOES, Long.class, ACUCAR);
        long mercados = jdbc.queryForObject(SQL_MERCADOS, Long.class, ACUCAR);
        assertThat(observacoes).isGreaterThan(mercados);
    }

    private static final String SQL_OBSERVACOES = """
            SELECT count(*) FROM preco_vigente pv
            JOIN produto p ON p.gtin = pv.gtin
            JOIN classe_produto c ON c.id = p.classe_id
            WHERE c.slug = ?
            """;

    private static final String SQL_MERCADOS = """
            SELECT count(DISTINCT pv.cnpj) FROM preco_vigente pv
            JOIN produto p ON p.gtin = pv.gtin
            JOIN classe_produto c ON c.id = p.classe_id
            WHERE c.slug = ?
            """;

    @Test
    @Order(6)
    @DisplayName("com um GTIN aceito, a mediana por classe bate com a view por SKU")
    void umGtinAceitoBateComAView() {
        BigDecimal porClasse = mediana(ItemSolicitado.porClasse(
                ACUCAR, java.util.Set.of(CAETE), 1));
        BigDecimal daView = precos.medianasRegionais(List.of(CAETE)).get(CAETE);

        // Os dois caminhos tem de dar o MESMO numero no caso limite, senao a
        // comparacao dos bracos do experimento mede a diferenca entre duas
        // medianas em vez de duas politicas de substituicao.
        assertThat(porClasse).isEqualByComparingTo(daView);
    }

    private BigDecimal mediana(ItemSolicitado solicitado) {
        List<ItemDaLista> itens = resolvedor.resolver(List.of(solicitado)).itens();
        Map<String, BigDecimal> medianas = precos.medianasPorItem(itens);
        return medianas.get(itens.get(0).id());
    }

    private long contar(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }
}
