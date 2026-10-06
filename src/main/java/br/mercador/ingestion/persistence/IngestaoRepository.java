package br.mercador.ingestion.persistence;

import br.mercador.ingestion.ObservacaoBruta;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Caminho de ESCRITA da ingestao.
 *
 * <p>Usa JdbcTemplate em vez de JPA de proposito: o que este codigo faz e upsert
 * em lote, e {@code ON CONFLICT} nao tem equivalente limpo em JPA - emular
 * exigiria um SELECT por linha. O caminho de LEITURA continua em JPA.
 */
@Repository
public class IngestaoRepository {

    private static final String UPSERT_PRODUTO = """
            INSERT INTO produto (gtin, descricao_canonica, unidade_medida, ncm, categoria)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (gtin) DO UPDATE SET
                ncm           = COALESCE(EXCLUDED.ncm, produto.ncm),
                categoria     = COALESCE(EXCLUDED.categoria, produto.categoria),
                atualizado_em = now()
            """;

    private static final String UPSERT_ESTABELECIMENTO = """
            INSERT INTO estabelecimento
                (cnpj, nome_fantasia, logradouro, numero, bairro, cep,
                 municipio, municipio_ibge, uf, latitude, longitude, confianca_geo)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (cnpj) DO UPDATE SET
                nome_fantasia = EXCLUDED.nome_fantasia,
                logradouro    = COALESCE(EXCLUDED.logradouro, estabelecimento.logradouro),
                numero        = COALESCE(EXCLUDED.numero, estabelecimento.numero),
                bairro        = COALESCE(EXCLUDED.bairro, estabelecimento.bairro),
                cep           = COALESCE(EXCLUDED.cep, estabelecimento.cep),
                municipio     = COALESCE(EXCLUDED.municipio, estabelecimento.municipio),
                latitude      = EXCLUDED.latitude,
                longitude     = EXCLUDED.longitude,
                confianca_geo = EXCLUDED.confianca_geo,
                atualizado_em = now()
            """;

    private static final String INSERIR_OBSERVACAO = """
            INSERT INTO observacao_preco
                (gtin, cnpj, valor, data_venda, coletado_em,
                 descricao_bruta, unidade_bruta, fonte, chave_origem)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT DO NOTHING
            """;

    private final JdbcTemplate jdbc;

    public IngestaoRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Grava um lote.
     *
     * <p>A ordem importa: produto e estabelecimento antes da observacao, que tem
     * chave estrangeira para os dois. E preciso deduplicar dentro do lote, senao
     * o mesmo GTIN repetido no lote gera conflito de linha consigo mesmo -
     * {@code ON CONFLICT} nao resolve duas atualizacoes da mesma chave no mesmo
     * comando.
     *
     * @return quantas observacoes foram efetivamente inseridas (as demais eram
     *         duplicadas de coletas anteriores, detectadas por {@code cod_nfce})
     */
    public int gravar(List<ObservacaoBruta> observacoes, String fonte) {
        if (observacoes.isEmpty()) {
            return 0;
        }

        // CNPJ fora do formato nao pode entrar: a coluna e VARCHAR(14) e a
        // observacao tem chave estrangeira para estabelecimento. Deixar passar
        // derrubaria o lote inteiro por causa de uma linha suja.
        List<ObservacaoBruta> validas = observacoes.stream()
                .filter(o -> somenteDigitos(o.cnpj(), 14) != null)
                .toList();

        if (validas.isEmpty()) {
            return 0;
        }

        gravarProdutos(deduplicar(validas, ObservacaoBruta::gtin));
        gravarEstabelecimentos(deduplicar(validas, ObservacaoBruta::cnpj));
        return gravarObservacoes(validas, fonte);
    }

    private static <C> Collection<ObservacaoBruta> deduplicar(
            List<ObservacaoBruta> observacoes,
            java.util.function.Function<ObservacaoBruta, C> chave) {
        Map<C, ObservacaoBruta> porChave = new LinkedHashMap<>();
        for (ObservacaoBruta o : observacoes) {
            porChave.put(chave.apply(o), o); // a ultima ocorrencia vence
        }
        return porChave.values();
    }

    private void gravarProdutos(Collection<ObservacaoBruta> unicos) {
        List<Object[]> parametros = unicos.stream()
                .map(o -> new Object[]{
                        o.gtin(),
                        textoOuPadrao(o.descricao(), "SEM DESCRICAO"),
                        o.unidade(),
                        o.ncm(),
                        o.categoria()})
                .toList();
        jdbc.batchUpdate(UPSERT_PRODUTO, parametros);
    }

    private void gravarEstabelecimentos(Collection<ObservacaoBruta> unicos) {
        List<Object[]> parametros = unicos.stream()
                .map(o -> new Object[]{
                        somenteDigitos(o.cnpj(), 14),
                        textoOuPadrao(o.nomeEstabelecimento(), "SEM NOME"),
                        o.logradouro(),
                        o.numero(),
                        o.bairro(),
                        somenteDigitos(o.cep(), 8),
                        o.municipio(),
                        o.municipioIbge(),
                        o.uf(),
                        o.latitude(),
                        o.longitude(),
                        o.confiancaGeo()})
                .toList();
        jdbc.batchUpdate(UPSERT_ESTABELECIMENTO, parametros);
    }

    private int gravarObservacoes(List<ObservacaoBruta> observacoes, String fonte) {
        List<Object[]> parametros = observacoes.stream()
                .map(o -> new Object[]{
                        o.gtin(),
                        somenteDigitos(o.cnpj(), 14),
                        o.valor(),
                        Timestamp.from(o.dataVenda()),
                        Timestamp.from(o.coletadoEm()),
                        o.descricao(),
                        o.unidade(),
                        fonte,
                        o.chaveOrigem()})
                .toList();

        int[] afetadas = jdbc.batchUpdate(INSERIR_OBSERVACAO, parametros);
        // ON CONFLICT DO NOTHING devolve 0 para a linha ignorada.
        return (int) Arrays.stream(afetadas).filter(n -> n > 0).count();
    }

    /** Colunas de largura fixa rejeitam lixo; melhor gravar null. */
    private static String somenteDigitos(String valor, int tamanhoExigido) {
        if (valor == null) {
            return null;
        }
        String limpo = valor.replaceAll("\\D", "");
        return limpo.length() == tamanhoExigido ? limpo : null;
    }

    private static String textoOuPadrao(String valor, String padrao) {
        return valor == null || valor.isBlank() ? padrao : valor.trim();
    }
}
