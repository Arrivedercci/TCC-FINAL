package br.mercador.ingestion.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Escrita do catalogo de classes (ADR-013 3) e da atribuicao de classe aos
 * produtos.
 *
 * <p>JdbcTemplate e nao JPA, pelo mesmo motivo do {@link IngestaoRepository}: o
 * que este codigo faz e upsert em lote, e {@code ON CONFLICT} nao tem
 * equivalente limpo em JPA.
 */
@Repository
public class ClasseDeProdutoRepository {

    /** Uma linha de {@code classes.csv}. */
    public record ClasseSeed(String slug, String rotulo, String unidadeMedida,
                             BigDecimal quantidadeEmbalagem) {
    }

    /**
     * Uma linha de {@code produto-classe.csv} que entra numa classe.
     *
     * @param apresentacao        o texto curado como esta no arquivo ("integral
     *                            1 L com tampa", "IQF zip 1 kg"). E a UNICA
     *                            coisa que distingue dois GTINs da mesma marca
     *                            dentro de uma classe: as outras duas colunas
     *                            descritivas sao obrigatoriamente iguais entre
     *                            membros, pelo invariante da 2.3.
     * @param unidadeMedida       derivado da {@code apresentacao} do proprio
     *                            GTIN, nao copiado da classe. E o que faz a
     *                            view {@code classe_inconsistente} ter o que
     *                            comparar.
     */
    public record ProdutoClasseSeed(long gtin, String classeSlug, String marca,
                                    String apresentacao, String unidadeMedida,
                                    BigDecimal quantidadeEmbalagem) {
    }

    private static final String UPSERT_CLASSE = """
            INSERT INTO classe_produto (slug, rotulo, unidade_medida, quantidade_embalagem)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (slug) DO UPDATE SET
                rotulo               = EXCLUDED.rotulo,
                unidade_medida       = EXCLUDED.unidade_medida,
                quantidade_embalagem = EXCLUDED.quantidade_embalagem
            """;

    /**
     * Atribui a classe e grava a apresentacao curada do GTIN.
     *
     * <p>UPDATE e nao INSERT, e so em produto que JA existe. Produto nasce de
     * observacao, e {@code descricao_canonica} e NOT NULL: criar a linha aqui
     * exigiria inventar uma descricao, que depois nao seria substituida pela da
     * nota (o upsert de observacao nao mexe nesse campo) e passaria a aparecer
     * na busca por termo. Um GTIN do catalogo sem nenhuma observacao
     * simplesmente nao recebe classe — ele nao tem preco em lugar nenhum, logo
     * nao muda recomendacao nenhuma.
     */
    private static final String ATRIBUIR_CLASSE = """
            UPDATE produto SET
                classe_id            = (SELECT id FROM classe_produto WHERE slug = ?),
                marca                = COALESCE(?, marca),
                apresentacao         = ?,
                unidade_medida       = ?,
                quantidade_embalagem = ?,
                atualizado_em        = now()
            WHERE gtin = ?
            """;

    private final JdbcTemplate jdbc;

    public ClasseDeProdutoRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int gravarClasses(List<ClasseSeed> classes) {
        if (classes.isEmpty()) {
            return 0;
        }
        int[][] r = jdbc.batchUpdate(UPSERT_CLASSE, classes, classes.size(), (ps, c) -> {
            ps.setString(1, c.slug());
            ps.setString(2, c.rotulo());
            ps.setString(3, c.unidadeMedida());
            ps.setBigDecimal(4, c.quantidadeEmbalagem());
        });
        return somar(r);
    }

    /** @return quantos produtos receberam classe (os que existiam no banco). */
    public int atribuirClasses(List<ProdutoClasseSeed> mapeamento) {
        if (mapeamento.isEmpty()) {
            return 0;
        }
        int[][] r = jdbc.batchUpdate(ATRIBUIR_CLASSE, mapeamento, mapeamento.size(), (ps, m) -> {
            ps.setString(1, m.classeSlug());
            ps.setString(2, m.marca());
            ps.setString(3, m.apresentacao());
            ps.setString(4, m.unidadeMedida());
            ps.setBigDecimal(5, m.quantidadeEmbalagem());
            ps.setLong(6, m.gtin());
        });
        return somar(r);
    }

    /**
     * As violacoes do invariante de substituibilidade (ADR-013 2.3).
     *
     * <p>Vazia e o unico resultado aceitavel. A carga recusa com o conteudo
     * desta lista na mensagem: falhar na carga e melhor que descobrir na
     * analise, quando o numero ja foi para a monografia.
     */
    public List<String> inconsistencias() {
        List<String> achados = new ArrayList<>();
        jdbc.query("""
                SELECT slug, gtin, unidade_do_produto, unidade_da_classe,
                       quantidade_do_produto, quantidade_da_classe
                FROM classe_inconsistente
                ORDER BY slug, gtin
                """, rs -> {
            achados.add("GTIN %d na classe '%s': produto e %s %s, classe e %s %s".formatted(
                    rs.getLong("gtin"), rs.getString("slug"),
                    rs.getString("unidade_do_produto"), rs.getBigDecimal("quantidade_do_produto"),
                    rs.getString("unidade_da_classe"), rs.getBigDecimal("quantidade_da_classe")));
        });
        return achados;
    }

    private static int somar(int[][] resultados) {
        int total = 0;
        for (int[] lote : resultados) {
            for (int linhas : lote) {
                total += Math.max(linhas, 0);
            }
        }
        return total;
    }
}
