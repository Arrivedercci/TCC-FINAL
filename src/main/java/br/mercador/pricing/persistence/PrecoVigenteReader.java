package br.mercador.pricing.persistence;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Leitura dos precos que alimentam a recomendacao.
 *
 * <p>Le das views materializadas, nao do log bruto: {@code preco_vigente} ja
 * resolveu "qual a ultima observacao de cada produto em cada mercado", que e
 * uma consulta cara para rodar a cada requisicao de usuario.
 */
@Repository
public class PrecoVigenteReader {

    private final NamedParameterJdbcTemplate jdbc;

    public PrecoVigenteReader(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Precos vigentes, indexados por CNPJ e depois por GTIN.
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

        var parametros = new MapSqlParameterSource()
                .addValue("gtins", gtins)
                .addValue("cnpjs", cnpjs)
                .addValue("idadeMaxima", idadeMaximaHoras);

        Map<String, Map<Long, BigDecimal>> porMercado = new HashMap<>();

        jdbc.query("""
                SELECT pv.gtin, pv.cnpj, pv.valor
                FROM preco_vigente pv
                WHERE pv.gtin IN (:gtins)
                  AND pv.cnpj IN (:cnpjs)
                  AND pv.idade_horas <= :idadeMaxima
                """, parametros, rs -> {
            String cnpj = rs.getString("cnpj").trim();
            porMercado.computeIfAbsent(cnpj, c -> new HashMap<>())
                    .put(rs.getLong("gtin"), rs.getBigDecimal("valor"));
        });

        return porMercado;
    }

    /**
     * Preco mediano regional por GTIN - base da imputacao de faltantes (ADR-007).
     *
     * <p>Um GTIN sem mediana nao aparece no mapa. Isso e proposital: significa
     * que o item nao tem preco em lugar nenhum da base, e o montador precisa
     * saber disso para tira-lo da conta em vez de imputar um zero.
     */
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
}
