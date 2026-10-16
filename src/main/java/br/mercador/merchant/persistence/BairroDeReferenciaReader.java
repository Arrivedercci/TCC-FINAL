package br.mercador.merchant.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Pontos de partida que o usuário pode escolher sem entregar a localização.
 *
 * <p>Existe porque a geolocalização do navegador exige contexto seguro e nem
 * sempre está disponível, e porque converter CEP em coordenada precisaria de
 * um geocodificador de terceiros — serviço pago acima de uma cota, e um
 * caminho por onde o endereço aproximado do usuário sairia do sistema. A base
 * já tem a informação necessária: todo estabelecimento tem bairro e
 * coordenada, então os pontos de referência saem dos próprios dados.
 *
 * <h2>O ponto é dos mercados, não do bairro</h2>
 *
 * <p>O ponto é o centro da nuvem de mercados daquele bairro, que não é o
 * centro geográfico do bairro. Para escolher uma origem isso é desejável — ele
 * cai dentro da área coberta pela coleta, e não num trecho do bairro onde não
 * há mercado nenhum. Mas tem um viés que convém declarar: num bairro onde os
 * mercados estão aglomerados, o ponto fica perto de todos eles e as distâncias
 * saem curtas; num bairro onde estão espalhados, pode ficar longe de todos. A
 * escolha de bairro, portanto, não é um estimador da posição do usuário — é uma
 * origem declarada, aproximada, e o ranking deve ser lido assim.
 *
 * <h2>Mediana e não média, por causa dos dados</h2>
 *
 * <p>A média parece a escolha óbvia e é a errada aqui, porque o campo
 * {@code bairro} da fonte tem rótulo errado. Em Caminho das Árvores, cinco
 * mercados estão agrupados num raio de 0,4 km e um sexto (REDEMIX) está a
 * 3,46 km dos outros cinco: o bairro gravado para ele não corresponde à sua
 * coordenada, que o ADR-009 já validou. A média é arrastada por esse ponto e
 * fica entre 0,39 km e 0,76 km de cada um dos cinco mercados corretos; a
 * mediana fica entre 0,11 km e 0,39 km. Medido, não estimado.
 *
 * <p>A mediana de latitude e de longitude é calculada de forma independente,
 * então o ponto não é a mediana geométrica — mas é robusto a rótulo trocado,
 * que é o defeito que os dados têm de fato. Um mercado mal rotulado num bairro
 * que só tem ele (há pelo menos um: a loja gravada em Chame-Chame tem
 * coordenada a 1,67 km do centro da coleta, a oito quilômetros do bairro real)
 * nenhuma estatística conserta: o rótulo é simplesmente falso, e só a correção
 * na origem resolve.
 *
 * <p>Não se usa {@code ST_Centroid(ST_Collect(...))}: em SRID 4326 ele é a
 * média planar das coordenadas em graus, ou seja exatamente a média que se
 * acabou de descartar.
 *
 * <h2>Por que o EXISTS</h2>
 *
 * <p>Um bairro cujos mercados não têm preço dentro da idade máxima produziria
 * um ranking vazio sem explicar por quê. O filtro faz a lista oferecer só
 * bairros que respondem, e faz a contagem exibida significar o que o usuário
 * vai encontrar.
 */
@Repository
public class BairroDeReferenciaReader {

    private static final String SQL = """
            SELECT e.bairro                AS bairro,
                   percentile_cont(0.5) WITHIN GROUP (ORDER BY e.latitude)  AS latitude,
                   percentile_cont(0.5) WITHIN GROUP (ORDER BY e.longitude) AS longitude,
                   COUNT(*)                AS mercados
            FROM estabelecimento e
            WHERE e.municipio_ibge = ?
              AND e.bairro IS NOT NULL
              AND btrim(e.bairro) <> ''
              AND EXISTS (
                    SELECT 1
                    FROM preco_vigente p
                    WHERE p.cnpj = e.cnpj
                      AND p.idade_horas <= ?)
            GROUP BY e.bairro
            ORDER BY mercados DESC, e.bairro
            """;

    private static final RowMapper<BairroDeReferencia> MAPEADOR =
            (rs, linha) -> new BairroDeReferencia(
                    rs.getString("bairro").trim(),
                    rs.getDouble("latitude"),
                    rs.getDouble("longitude"),
                    rs.getInt("mercados"));

    private final JdbcTemplate jdbc;

    public BairroDeReferenciaReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Os bairros com mercado ativo no município, do mais povoado ao menos.
     *
     * @param municipioIbge    o mesmo filtro do ADR-009: raio não substitui
     *                         município
     * @param idadeMaximaHoras idade máxima do preço, em horas
     */
    public List<BairroDeReferencia> buscar(int municipioIbge, double idadeMaximaHoras) {
        return jdbc.query(SQL, MAPEADOR, municipioIbge, idadeMaximaHoras);
    }
}
