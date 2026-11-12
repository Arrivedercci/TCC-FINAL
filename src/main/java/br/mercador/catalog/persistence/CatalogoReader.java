package br.mercador.catalog.persistence;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Leitura do catalogo de classes de produto (ADR-013) e das descricoes
 * canonicas dos GTINs.
 *
 * <p>JDBC e nao JPA: sao consultas de leitura com agregacao de membros, e
 * mapear isso em JPA pediria uma entidade e uma colecao para devolver duas
 * colunas. O caminho JPA continua sendo o {@link ProdutoRepository}, que faz
 * busca por similaridade.
 */
@Repository
public class CatalogoReader {

    /**
     * Um membro da classe: a marca que o usuario ve e pode desmarcar.
     *
     * @param apresentacao transcricao curada do GTIN ("integral 1 L com tampa").
     *                     Serve para distinguir dois membros da MESMA marca —
     *                     Betania tem dois codigos de leite, a Finna tres de
     *                     farinha — porque unidade e quantidade sao iguais entre
     *                     membros por forca do invariante da ADR-013 2.3. Nulo
     *                     em base carregada antes da migracao V3; quem exibe
     *                     trata nulo como "nada a acrescentar".
     */
    public record Membro(long gtin, String marca, String apresentacao) {
    }

    /**
     * Uma classe com seus membros.
     *
     * <p>Membro aqui e GTIN CLASSIFICADO NO BANCO, o que em pratica significa
     * GTIN que tem observacao: a carga so atribui classe a produto existente, e
     * produto nasce de observacao. Oferecer ao usuario uma marca sem preco em
     * lugar nenhum seria oferecer uma escolha que nao muda nada.
     */
    public record ClasseDoCatalogo(
            short id,
            String slug,
            String rotulo,
            String unidadeMedida,
            BigDecimal quantidadeEmbalagem,
            List<Membro> membros
    ) {
        public ClasseDoCatalogo {
            membros = membros == null ? List.of() : List.copyOf(membros);
        }

        public java.util.Set<Long> gtinsDosMembros() {
            return membros.stream().map(Membro::gtin)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
        }
    }

    private static final String SELECT_CLASSES = """
            SELECT c.id, c.slug, c.rotulo, c.unidade_medida, c.quantidade_embalagem,
                   p.gtin, p.marca, p.apresentacao
            FROM classe_produto c
            LEFT JOIN produto p ON p.classe_id = c.id
            %s
            ORDER BY c.rotulo, p.gtin
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public CatalogoReader(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Uma classe por slug, INCLUSIVE sem membro.
     *
     * <p>Ao contrario de {@link #buscar(String)}, aqui a classe vazia volta de
     * proposito: quem chama e o {@code ResolvedorDeItens}, e a mensagem de erro
     * dele distingue "a classe X nao tem nenhum membro com preco na base" de
     * "classe desconhecida: X". Sao erros diferentes — um e lacuna de dado, o
     * outro e slug errado — e colapsar os dois num 400 generico tiraria do
     * cliente a unica informacao que diz qual deles aconteceu.
     */
    public Map<String, ClasseDoCatalogo> porSlugs(Collection<String> slugs) {
        if (slugs.isEmpty()) {
            return Map.of();
        }
        List<ClasseDoCatalogo> achadas = consultar(
                SELECT_CLASSES.formatted("WHERE c.slug IN (:slugs)"),
                new MapSqlParameterSource("slugs", slugs));
        Map<String, ClasseDoCatalogo> porSlug = new LinkedHashMap<>();
        for (ClasseDoCatalogo c : achadas) {
            porSlug.put(c.slug(), c);
        }
        return porSlug;
    }

    /**
     * Classes cujo rotulo ou slug contem o termo, EXCETO as sem membro.
     * Termo vazio devolve todas as que tem membro.
     *
     * <p>{@code ILIKE} e nao similaridade de trigrama, ao contrario da busca de
     * produtos: sao dez classes, nao as 404 descricoes do censo, e a
     * similaridade existe para resolver erro de digitacao num espaco grande. Em
     * dez linhas ela so adicionaria falso positivo.
     *
     * <h2>Classe sem membro nao entra (classe-de-produto.md 7.1)</h2>
     *
     * <p>O {@code LEFT JOIN} abaixo traz a classe mesmo sem produto apontando
     * para ela, e e preciso que traga: a consulta e a mesma de
     * {@link #porSlugs}. Mas oferecer ao app uma classe de zero marcas e
     * oferecer uma escolha que SO pode dar 400, porque o dominio recusa
     * conjunto aceito vazio. O argumento e o mesmo de
     * {@link ClasseDoCatalogo} um nivel acima: oferecer uma marca sem preco em
     * lugar nenhum seria oferecer uma escolha que nao muda nada.
     *
     * <p>Acontece de verdade: {@code farinha-mandioca-1kg} saiu da cesta no
     * censo de 10/11 e nenhum dos seus 5 GTINs tem observacao, logo nenhum
     * recebeu {@code classe_id}.
     *
     * <p>Filtrado em Java e nao no SQL para a consulta continuar sendo UMA, a
     * mesma dos dois metodos. Um {@code HAVING count(p.gtin) > 0} exigiria
     * agrupar, e entao {@code porSlugs} precisaria de SQL proprio so para NAO
     * filtrar — duas consultas para manter divergentes.
     */
    public List<ClasseDoCatalogo> buscar(String termo) {
        boolean semTermo = termo == null || termo.isBlank();
        return consultar(
                SELECT_CLASSES.formatted(semTermo ? ""
                        : "WHERE c.rotulo ILIKE :termo OR c.slug ILIKE :termo"),
                new MapSqlParameterSource("termo",
                        semTermo ? null : "%" + termo.trim() + "%"))
                .stream()
                .filter(classe -> !classe.membros().isEmpty())
                .toList();
    }

    private List<ClasseDoCatalogo> consultar(String sql, MapSqlParameterSource parametros) {
        Map<Short, ClasseDoCatalogo> parciais = new LinkedHashMap<>();
        Map<Short, List<Membro>> membros = new HashMap<>();

        jdbc.query(sql, parametros, rs -> {
            short id = rs.getShort("id");
            parciais.computeIfAbsent(id, i -> {
                try {
                    return new ClasseDoCatalogo(i, rs.getString("slug"), rs.getString("rotulo"),
                            rs.getString("unidade_medida"),
                            rs.getBigDecimal("quantidade_embalagem"), List.of());
                } catch (java.sql.SQLException e) {
                    throw new IllegalStateException("lendo classe_produto", e);
                }
            });
            long gtin = rs.getLong("gtin");
            if (!rs.wasNull()) {
                membros.computeIfAbsent(id, i -> new ArrayList<>())
                        .add(new Membro(gtin, rs.getString("marca"),
                                rs.getString("apresentacao")));
            }
        });

        List<ClasseDoCatalogo> saida = new ArrayList<>(parciais.size());
        for (var e : parciais.entrySet()) {
            ClasseDoCatalogo c = e.getValue();
            saida.add(new ClasseDoCatalogo(c.id(), c.slug(), c.rotulo(), c.unidadeMedida(),
                    c.quantidadeEmbalagem(), membros.getOrDefault(e.getKey(), List.of())));
        }
        return List.copyOf(saida);
    }

    /** Descricao canonica de cada GTIN, para rotular item no modo SKU. */
    public Map<Long, String> descricoes(Collection<Long> gtins) {
        if (gtins.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> saida = new HashMap<>();
        jdbc.query("""
                SELECT p.gtin, p.descricao_canonica
                FROM produto p
                WHERE p.gtin IN (:gtins)
                """,
                new MapSqlParameterSource("gtins", gtins),
                rs -> {
                    saida.put(rs.getLong("gtin"), rs.getString("descricao_canonica"));
                });
        return Map.copyOf(saida);
    }
}
