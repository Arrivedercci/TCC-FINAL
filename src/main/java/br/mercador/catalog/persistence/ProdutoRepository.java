package br.mercador.catalog.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProdutoRepository extends JpaRepository<ProdutoEntity, Long> {

    /**
     * Busca por similaridade de trigrama (pg_trgm) - resolve o texto livre que
     * o usuario digita ("leite") para GTINs candidatos.
     *
     * <p>Usa {@code word_similarity} e NAO {@code similarity}. A diferenca
     * decide se a busca funciona:
     *
     * <p>{@code similarity(a, b)} divide a intersecao dos trigramas pela UNIAO.
     * O termo "leite" tem 6 trigramas; "LEITE UHT INTEGRAL BETANIA 1L" tem mais
     * de 30. Mesmo com o termo inteiro contido na descricao, a similaridade fica
     * em torno de 0,17 - abaixo do limiar padrao de 0,3 do pg_trgm. A busca
     * devolveria vazio para o caso que ela mais precisa acertar.
     *
     * <p>{@code word_similarity(termo, alvo)} compara os trigramas do termo com
     * a melhor extensao continua do alvo, e nao com o alvo inteiro. "leite"
     * dentro daquela descricao da perto de 1,0. A ordem dos argumentos importa:
     * o termo curto vem primeiro.
     *
     * <p>Usa a funcao e nao o operador {@code <%} de proposito: o operador le o
     * limiar de uma variavel de sessao ({@code word_similarity_threshold}), o
     * que esconde o parametro do chamador. O custo e nao usar o indice GIN - a
     * varredura sequencial e irrelevante na ordem de grandeza deste catalogo, e
     * vira problema so se o catalogo crescer para dezenas de milhares.
     */
    @Query(value = """
            SELECT * FROM produto
            WHERE word_similarity(:termo, descricao_canonica) >= :limiar
            ORDER BY word_similarity(:termo, descricao_canonica) DESC,
                     descricao_canonica
            LIMIT :limite
            """, nativeQuery = true)
    List<ProdutoEntity> buscarPorSimilaridade(@Param("termo") String termo,
                                              @Param("limiar") double limiar,
                                              @Param("limite") int limite);
}
