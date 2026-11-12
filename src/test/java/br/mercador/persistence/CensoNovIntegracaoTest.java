package br.mercador.persistence;

import br.mercador.ingestion.persistence.ClasseDeProdutoRepository;
import br.mercador.ingestion.persistence.IngestaoRepository;
import br.mercador.ingestion.seed.CargaDaBaseReal;
import br.mercador.ingestion.seed.CargaDeClasses;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A carga do censo por GTIN de 10/11/2026 contra PostGIS real.
 *
 * <p>Afirma o que o gerador {@code gerar_carga_censo10nov.py} promete: 1027
 * observacoes em 130 mercados e 52 GTINs (a unica fora e o fardo FD30), as
 * duas classes novas com os seus membros, as exclusoes de classe confirmadas
 * em 10/11 sem classe, o invariante de substituibilidade valendo e a carga
 * idempotente.
 *
 * <p>Ordenado como o {@link ClasseDeProdutoIntegracaoTest}: a carga acontece
 * uma vez e os testes seguintes leem o banco que ela deixou.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Censo de 10/11 contra PostGIS real")
class CensoNovIntegracaoTest {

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

    private static final String CENSO = "seed/observacoes-censo-10nov.csv";
    private static final String FONTE = "censo-manual-gtin-10nov";

    /** Exclusoes de classe confirmadas no censo de 10/11. */
    private static final long SIOL_500ML = 7896248100816L;
    private static final long AVIACAO_LATA = 7896331100051L;
    private static final long EKOBOM_FEIJAO = 7898963108399L;
    private static final long EKOBOM_ACUCAR = 7898963108993L;
    private static final long AGROVALE_2O_CODIGO = 7898060250038L;

    /** Os dois codigos de leite Betania: mesma marca, mesma classe. */
    private static final long BETANIA_COM_TAMPA = 7898403782387L;
    private static final long BETANIA_SEM_TAMPA = 7898403780130L;

    @Autowired private IngestaoRepository ingestao;
    @Autowired private ProjecoesService projecoes;
    @Autowired private CargaDeClasses classes;
    @Autowired private ClasseDeProdutoRepository repositorio;
    @Autowired private JdbcTemplate jdbc;

    private void carregarOCenso() throws IOException {
        new CargaDaBaseReal(ingestao, projecoes, classes, CENSO, FONTE).run();
    }

    @Test
    @Order(1)
    @DisplayName("a carga grava 1027 observacoes, 130 mercados e 52 GTINs, sem violar o invariante")
    void cargaPassa() throws IOException {
        carregarOCenso();

        assertThat(contar("SELECT count(*) FROM observacao_preco")).isEqualTo(1027);
        assertThat(contar("SELECT count(DISTINCT cnpj) FROM observacao_preco")).isEqualTo(130);
        assertThat(contar("SELECT count(DISTINCT gtin) FROM observacao_preco")).isEqualTo(52);
        assertThat(contar("SELECT count(*) FROM classe_produto")).isEqualTo(10);
        assertThat(repositorio.inconsistencias()).isEmpty();

        // Todo produto classificado tem marca, que a tela usa para dizer qual foi contada.
        assertThat(contar("SELECT count(*) FROM produto WHERE classe_id IS NOT NULL AND marca IS NULL"))
                .isZero();
    }

    @Test
    @Order(2)
    @DisplayName("as classes novas entram com todos os membros do censo")
    void classesNovas() {
        assertThat(membros("farinha-trigo-tipo1-1kg")).isEqualTo(9);
        assertThat(membros("coxa-frango-congelada-1kg")).isEqualTo(7);
        // 53 GTINs no censo, 52 com observacao (Super Ouro sem nenhuma),
        // menos as 5 exclusoes de classe que tem observacao.
        assertThat(contar("SELECT count(*) FROM produto WHERE classe_id IS NOT NULL")).isEqualTo(47);
    }

    @Test
    @Order(3)
    @DisplayName("a apresentacao curada chega ao banco e distingue os codigos da mesma marca")
    void apresentacaoNoBanco() {
        // Migracao V3. Sem isto, os dois codigos de leite Betania ficam com
        // marca, unidade e quantidade IDENTICAS no banco — o invariante da 2.3
        // obriga as duas ultimas a serem iguais —, e a tela mostra duas linhas
        // "Betania" que ninguem consegue separar.
        assertThat(apresentacao(BETANIA_COM_TAMPA)).isEqualTo("integral 1 L com tampa");
        assertThat(apresentacao(BETANIA_SEM_TAMPA)).isEqualTo("integral 1 L");

        // E chega para todos: apresentacao nula num GTIN classificado seria uma
        // marca que a folha nao sabe rotular.
        assertThat(contar("""
                SELECT count(*) FROM produto
                WHERE classe_id IS NOT NULL AND (apresentacao IS NULL OR apresentacao = '')
                """)).isZero();
    }

    @Test
    @Order(4)
    @DisplayName("as exclusoes de classe entram como produto, mas sem classe")
    void exclusoesFicamSemClasse() {
        for (long gtin : new long[] {SIOL_500ML, AVIACAO_LATA, EKOBOM_FEIJAO, EKOBOM_ACUCAR,
                AGROVALE_2O_CODIGO}) {
            assertThat(jdbc.queryForObject(
                    "SELECT classe_id IS NULL FROM produto WHERE gtin = ?", Boolean.class, gtin))
                    .as("GTIN %d deve existir e ficar fora de classe", gtin)
                    .isTrue();
        }
        // O fardo FD30 do Sendas nao entra: so as duas lojas de varejo.
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM observacao_preco WHERE gtin = ?", Long.class,
                AGROVALE_2O_CODIGO)).isEqualTo(2);
    }

    @Test
    @Order(5)
    @DisplayName("rodar a carga de novo nao grava nada")
    void idempotente() throws IOException {
        long obsAntes = contar("SELECT count(*) FROM observacao_preco");
        long classificadosAntes = contar("SELECT count(*) FROM produto WHERE classe_id IS NOT NULL");

        carregarOCenso();

        assertThat(contar("SELECT count(*) FROM observacao_preco")).isEqualTo(obsAntes);
        assertThat(contar("SELECT count(*) FROM produto WHERE classe_id IS NOT NULL"))
                .isEqualTo(classificadosAntes);
        assertThat(repositorio.inconsistencias()).isEmpty();
    }

    private String apresentacao(long gtin) {
        return jdbc.queryForObject(
                "SELECT apresentacao FROM produto WHERE gtin = ?", String.class, gtin);
    }

    private long membros(String slug) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM produto p
                JOIN classe_produto c ON c.id = p.classe_id
                WHERE c.slug = ?
                """, Long.class, slug);
    }

    private long contar(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
