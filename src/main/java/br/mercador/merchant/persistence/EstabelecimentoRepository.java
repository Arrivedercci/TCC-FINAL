package br.mercador.merchant.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface EstabelecimentoRepository extends JpaRepository<EstabelecimentoEntity, String> {

    /**
     * Pre-filtro do ADR-009, fase 1: raio euclidiano E mesmo municipio.
     *
     * <p>O filtro por municipio nao e redundante com o raio. Uma consulta com
     * centro em Salvador e raio de 15 km alcanca Vera Cruz, na Ilha de
     * Itaparica - 14 km em linha reta, mas do outro lado da Baia de Todos os
     * Santos. Sem o filtro, um mercado inalcancavel disputa o ranking de igual
     * para igual com mercados realmente proximos.
     *
     * <p>A distancia definitiva vem do OSRM, calculada so para os finalistas.
     */
    @Query(value = """
            SELECT * FROM estabelecimento e
            WHERE e.municipio_ibge = :municipioIbge
              AND ST_DWithin(
                    e.localizacao::geography,
                    ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                    :raioMetros)
            ORDER BY e.localizacao::geography <-> ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
            LIMIT :limite
            """, nativeQuery = true)
    List<EstabelecimentoEntity> buscarNoRaio(@Param("latitude") double latitude,
                                             @Param("longitude") double longitude,
                                             @Param("raioMetros") double raioMetros,
                                             @Param("municipioIbge") int municipioIbge,
                                             @Param("limite") int limite);
}
