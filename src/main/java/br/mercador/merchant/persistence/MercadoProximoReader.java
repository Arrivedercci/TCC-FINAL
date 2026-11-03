package br.mercador.merchant.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Pre-filtro geografico do ADR-009, fase 1.
 *
 * <p>JdbcTemplate com RowMapper explicito em vez de JPA: a consulta usa funcoes
 * do PostGIS e uma coluna gerada que a entidade nem mapeia. Deixar o Hibernate
 * adivinhar tipos de um {@code SELECT *} nativo e fonte de surpresa; aqui cada
 * coluna e lida com o tipo que se espera dela.
 */
@Repository
public class MercadoProximoReader {

    /**
     * ATENCAO a {@code ST_MakePoint(longitude, latitude)}: e (X, Y), ou seja
     * LONGITUDE PRIMEIRO. Trocar a ordem nao da erro - da resultado errado em
     * silencio, com os mercados de Salvador aparecendo na Somalia.
     */
    private static final String SQL = """
            SELECT e.cnpj,
                   e.nome_fantasia,
                   e.bairro,
                   e.latitude,
                   e.longitude,
                   ST_Distance(
                       e.localizacao::geography,
                       ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography
                   ) / 1000.0 AS distancia_km
            FROM estabelecimento e
            WHERE e.municipio_ibge = ?
              AND ST_DWithin(
                    e.localizacao::geography,
                    ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography,
                    ?)
            ORDER BY distancia_km
            LIMIT ?
            """;

    private static final RowMapper<MercadoProximo> MAPEADOR = (rs, linha) -> new MercadoProximo(
            rs.getString("cnpj").trim(),
            rs.getString("nome_fantasia"),
            rs.getString("bairro"),
            rs.getDouble("latitude"),
            rs.getDouble("longitude"),
            rs.getDouble("distancia_km"));

    private final JdbcTemplate jdbc;

    public MercadoProximoReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Mercados no raio, no mesmo municipio do usuario.
     *
     * <p>O filtro por municipio nao e redundante com o raio: um raio de 15 km a
     * partir do centro de Salvador alcanca Vera Cruz, na Ilha de Itaparica, que
     * so se chega de ferry.
     */
    public List<MercadoProximo> buscar(double latitude, double longitude,
                                       double raioKm, int municipioIbge, int limite) {
        return jdbc.query(SQL, MAPEADOR,
                longitude, latitude,          // ST_MakePoint do SELECT
                municipioIbge,
                longitude, latitude,          // ST_MakePoint do ST_DWithin
                raioKm * 1000.0,              // ST_DWithin em geography usa METROS
                limite);
    }
}
