package br.mercador.pricing.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * CRUD do log de observacoes.
 *
 * <p>A leitura que alimenta a recomendacao NAO passa por aqui: esta em
 * {@link PrecoVigenteReader}, com JdbcTemplate e mapeamento explicito. Query
 * nativa devolvendo {@code Object[]} obriga a adivinhar tipos de coluna, e o
 * erro so aparece em runtime.
 */
public interface PrecoVigenteRepository extends JpaRepository<ObservacaoPrecoEntity, Long> {
}
